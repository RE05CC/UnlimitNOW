#!/usr/bin/env python3
"""Offline triage of resolved Android dependencies against OSV snapshots.

Requires Python 3.11+ and packaging. No project data is sent anywhere.
Accepts Gradle releaseRuntimeClasspath output, a Cargo.lock or cargo tree
--prefix none output, and local Maven/all.zip and crates.io/all.zip files.
This screens version records, not reachability, vendored code or native AARs.
"""
import argparse
from collections import defaultdict
import hashlib
import json
from pathlib import Path
import re
import tomllib
import zipfile

from packaging.version import InvalidVersion, Version


def maven_components(report):
    result = defaultdict(set)
    for line in report.splitlines():
        if " FAILED" in line:
            raise ValueError("Unresolved component in releaseRuntimeClasspath")
        if "(c)" in line or "(n)" in line:
            continue
        entry = re.search(r"--- ([\w.-]+:[\w.-]+)(?::\S+)?(?: -> \S+)?", line)
        if not entry:
            continue
        name = entry[1]
        coordinate = entry[0][4:].split(" -> ")[-1]
        if coordinate.count(":") == 2:
            name, resolved = coordinate.rsplit(":", 1)
        elif ":" not in coordinate:
            resolved = coordinate
        else:
            raise ValueError(f"Missing component version for {name}")
        result[name].add(resolved)
    if not result:
        raise ValueError("Empty Gradle dependency report")
    return result


def rust_components(report):
    result = defaultdict(set)
    if "[[package]]" in report:
        for pkg in tomllib.loads(report)["package"]:
            if pkg.get("source", "").startswith("registry+"):
                result[pkg["name"]].add(pkg["version"])
    else:
        for line in report.splitlines():
            entry = re.match(r"^([\w.-]+) v(\S+)(?: \(\*\))?$", line)
            if entry:
                result[entry[1]].add(entry[2])
    if not result:
        raise ValueError("Empty Cargo report")
    return result


def comparable(version):
    # Treat Guava's Android and JRE variants as the same numbered release.
    return Version(re.sub(r"-(android|jre)$", "", version))


def affected(artifact, resolved):
    """Return 'match', 'review' for ambiguous records, or None."""
    versions = artifact.get("versions", [])
    if resolved in versions:
        return "match"
    evaluated = False
    ambiguous = False
    for span in artifact.get("ranges", []):
        if span["type"] not in ("SEMVER", "ECOSYSTEM"):
            continue
        try:
            version = comparable(resolved)
            active = False
            for event in span["events"]:
                key, bound = next(iter(event.items()))
                if key == "introduced":
                    active = bound == "0" or version >= comparable(bound)
                elif key in ("fixed", "limit", "last_affected"):
                    if active and (version < comparable(bound) or
                                   (key == "last_affected" and version == comparable(bound))):
                        return "match"
                    active = False
                else:
                    ambiguous = True
            if active:
                return "match"
            evaluated = True
        except InvalidVersion:
            ambiguous = True
    if ambiguous or (not evaluated and not versions):
        return "review"
    return None


def scan(snapshot, ecosystem, components):
    findings = set()
    print(f"{ecosystem}  {sum(map(len, components.values()))} versions  "
          f"snapshot sha256 {hashlib.sha256(snapshot.read_bytes()).hexdigest()}")
    with zipfile.ZipFile(snapshot) as archive:
        for path in archive.namelist():
            if not path.endswith(".json"):
                continue
            advisory = json.loads(archive.read(path))
            if advisory.get("withdrawn"):
                continue
            for entry in advisory.get("affected", []):
                package = entry.get("package", {})
                name = package.get("name")
                if package.get("ecosystem") != ecosystem or name not in components:
                    continue
                for resolved in components[name]:
                    status = affected(entry, resolved)
                    if status:
                        findings.add((status, name, resolved, advisory["id"]))
    for finding in sorted(findings):
        print(*finding)
    return len(findings)


if __name__ == "__main__":
    options = argparse.ArgumentParser(description=__doc__)
    for arg in ("gradle_report", "cargo_report", "osv_maven", "osv_crates"):
        options.add_argument(arg, type=Path)
    args = options.parse_args()
    count = scan(args.osv_maven, "Maven", maven_components(args.gradle_report.read_text()))
    count += scan(args.osv_crates, "crates.io", rust_components(args.cargo_report.read_text()))
    print(f"{count} advisory records require review")
    raise SystemExit(1 if count else 0)

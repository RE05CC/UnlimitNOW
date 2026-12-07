#!/usr/bin/env python3
"""Audit the resolved runtime, merged APK manifest, compiled code and Android source."""

import re
import subprocess
import sys
import zipfile
from pathlib import Path

ANDROID = Path(__file__).resolve().parents[1]
FORBIDDEN = re.compile(
    r"play-services-ads|play-services-measurement|user-messaging-platform|firebase-analytics"
    r"|com[./]google[./]android[./](?:gms[./](?:ads|internal[./](?:ads|consent_sdk))|ump)"
    r"|ACCESS_ADSERVICES_|google\.android\.gms\.permission\.AD_ID"
    r"|ca-app-pub-\d+|googleads\.g\.doubleclick\.net|googleadservices\.com",
    re.IGNORECASE,
)


def check(label: str, contents: str) -> None:
    match = FORBIDDEN.search(contents)
    if match:
        raise SystemExit(f"{label} contains a developer advertising marker: {match[0]}")


def main() -> None:
    if len(sys.argv) != 4:
        raise SystemExit("Usage: audit_release_ads.py APK RELEASE_RUNTIME_REPORT AAPT2")

    apk, runtime_report, aapt2 = sys.argv[1:]
    runtime = Path(runtime_report).read_text()
    if not re.search(r"io\.github\.webrtc-sdk:android", runtime) and not re.search(
        r"io\.github\.webrtc-sdk\tandroid\t", runtime
    ):
        raise SystemExit("The runtime report is missing the WebRTC dependency")
    check("Resolved release runtime", runtime)

    manifest = subprocess.check_output(
        [aapt2, "dump", "xmltree", "--file", "AndroidManifest.xml", apk], text=True
    )
    check("Merged APK manifest", manifest)
    if "com.opencloudgaming.opennow.AndroidQueueStatusService" not in manifest and ".AndroidQueueStatusService" not in manifest:
        raise SystemExit("The APK manifest is missing the NVIDIA queue notification service")

    for source in (ANDROID / "app/src/main").rglob("*"):
        if source.suffix in {".kt", ".java", ".xml"}:
            check(str(source.relative_to(ANDROID)), source.read_text())

    with zipfile.ZipFile(apk) as archive:
        dex_files = [
            entry for entry in archive.namelist() if re.fullmatch(r"classes\d*\.dex", entry)
        ]
        if not dex_files:
            raise SystemExit("No compiled DEX found in APK")
        for entry in dex_files:
            check(entry, archive.read(entry).decode("latin-1"))
        if not any(name.endswith("/OpenNOW-MIT.txt") for name in archive.namelist()):
            raise SystemExit("Missing upstream MIT notice in APK")
    print(f"Advertising audit passed for Android source, resolved release runtime, manifest and {len(dex_files)} DEX files.")


if __name__ == "__main__":
    main()

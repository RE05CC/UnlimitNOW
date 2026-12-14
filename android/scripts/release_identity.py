#!/usr/bin/env python3
"""Validate an UnlimitNOW Android APK or sign the local build with the Renaissance key.

Default operation verifies a signed production APK. --unsigned inspects a
candidate before signing. --sign-to only accepts the local ARM64 release output.
Do not place signing material inside the source tree or pass passwords on the CLI.
"""
import argparse
import hashlib
import os
from pathlib import Path
import re
import shutil
import struct
import subprocess
import tempfile
import zipfile


REPO = Path(__file__).resolve().parents[2]
CANDIDATE = REPO / "android/app/build/outputs/apk/release/app-release-unsigned.apk"
APPLICATION_ID = "io.github.re05cc.unlimitnow"
LEGACY_CERT_SHA256 = "ea80a6ae25d4cb50179b1b71a247239272c7d6b4710829c341dd4fa45d368bc5"
CERT_SHA256 = "009485595a380e8078b231df073e912341dc33afa1090d1de72d61a8590056c0"
FIRST_RENAISSANCE_RELEASE = 222
ALIAS = "unlimitnow"


def require(condition, message):
    if not condition:
        raise ValueError(message)


def execute(*args):
    # Do not print the command, private paths or stderr on signing failures.
    result = subprocess.run(args, stdin=subprocess.DEVNULL, capture_output=True)
    require(result.returncode == 0, f"{Path(args[0]).name} verification or operation failed")
    return result.stdout


def inspect_elf(data):
    require(data[:6] == b"\x7fELF\x02\x01" and int.from_bytes(data[18:20], "little") == 183,
            "Native library is not AArch64 little-endian ELF64")
    offset = struct.unpack_from("<Q", data, 32)[0]
    size, count = struct.unpack_from("<HH", data, 54)
    require(size >= 56 and offset + size * count <= len(data), "Malformed ELF headers")
    loads = 0
    for i in range(count):
        kind, _, file_offset, address, _, _, _, align = struct.unpack_from("<II6Q", data, offset + i * size)
        if kind == 1:  # PT_LOAD
            loads += 1
            require(align >= 16384 and align & (align - 1) == 0 and
                    (address - file_offset) % 16384 == 0, "Incompatible ELF load segment")
    require(loads > 0, "Missing load segments")


def inspect_signature(report, *, legacy=False):
    expected = LEGACY_CERT_SHA256 if legacy else CERT_SHA256
    digests = re.findall(r"certificate SHA-256 digest: ([\da-fA-F]+)", report)
    require("Number of signers: 1\n" in report and
            {digest.lower() for digest in digests} == {expected},
            "Production signing identity mismatch")
    for version in ("v2", "v3"):
        require(re.search(rf"Verified using {version} scheme .*: true$", report, re.MULTILINE),
                f"Missing {version} signature")


def inspect_apk(path, tools, signed, *, legacy=False):
    execute(tools / "zipalign", "-c", "-P", "16", "4", path)
    metadata = execute(tools / "aapt2", "dump", "badging", path).decode()
    package = re.search(r"^package: name='([^']+)' versionCode='(\d+)' versionName='([^']+)'", metadata)
    require(package and package[1] == APPLICATION_ID, "Wrong Android application ID")
    require("application-debuggable" not in metadata, "Refusing a debuggable app")
    with zipfile.ZipFile(path) as archive:
        names = archive.namelist()
        require(len(names) == len(set(names)), "Duplicate APK entry")
        for notice in ("OpenNOW-MIT.txt", "Opus-LICENSE.txt", "WebRTC-Third-Party-Notices.md"):
            require("assets/licenses/" + notice in names, "Missing license notice")
        libs = [name for name in names if name.startswith("lib/") and name.endswith(".so")]
        for name in ("libopennow_nvst.so", "libopennow_native.so", "libjingle_peerconnection_so.so"):
            require("lib/arm64-v8a/" + name in libs, "Missing native component")
        for lib in libs:
            require(lib.startswith("lib/arm64-v8a/"), "Unexpected ABI")
            inspect_elf(archive.read(lib))
    if signed:
        report = execute(tools / "apksigner", "verify", "--verbose", "--print-certs", path)
        inspect_signature(report.decode().replace("\r\n", "\n"), legacy=legacy)
        require(legacy or int(package[2]) >= FIRST_RENAISSANCE_RELEASE,
                "Signed app predates the Renaissance release")
    else:
        require(b"APK Sig Block 42" not in path.read_bytes() and
                not any(re.fullmatch(r"META-INF/[^/]+\.SF", n, re.I) for n in names),
                "Expected an unsigned APK")
    print(f"{APPLICATION_ID} {package[3]} ({package[2]}) | {len(libs)} ARM64 libraries | 16 KiB checks passed")
    print(f"APK SHA-256 {hashlib.sha256(path.read_bytes()).hexdigest()}")
    print(f"Verified v2/v3 certificate {LEGACY_CERT_SHA256 if legacy else CERT_SHA256}" if signed else "UNSIGNED – cannot be installed")
    return int(package[2])


def private_file(name):
    location = os.getenv(name)
    require(location, f"Mount the protected private file and set {name}")
    path = Path(location).resolve()
    require(path.is_file() and not path.is_relative_to(REPO) and
            path.stat().st_uid == os.getuid() and path.stat().st_mode & 0o077 == 0,
            f"{name} requires an owner-only file outside the repository")
    return path


def sign(tools, output):
    require(not output.exists() and not output.is_symlink(), "Destination must be new")
    require(output.suffix == ".apk", "Use an .apk destination")
    parent = output.parent.resolve(strict=True)
    require(not parent.is_relative_to(REPO) and parent.stat().st_uid == os.getuid() and
            parent.stat().st_mode & 0o077 == 0, "Use a private output directory outside the repository")
    store = private_file("UNLIMITNOW_KEYSTORE")
    password = private_file("UNLIMITNOW_KEYSTORE_PASSWORD_FILE")
    cert = execute("keytool", "-exportcert", "-alias", ALIAS, "-keystore", store,
                   "-storepass:file", password)
    require(hashlib.sha256(cert).hexdigest() == CERT_SHA256, "Wrong key, signing blocked")
    with tempfile.TemporaryDirectory(dir=output.parent) as temp:
        source = Path(temp) / "candidate.apk"
        shutil.copyfile(CANDIDATE, source)
        require(inspect_apk(source, tools, signed=False) >= FIRST_RENAISSANCE_RELEASE,
                "Version must advance beyond 3.1.0-dev")
        dest = Path(temp) / "signed.apk"
        execute(tools / "apksigner", "sign", "--ks", store, "--ks-key-alias", ALIAS,
                "--ks-pass", f"file:{password}", "--v4-signing-enabled", "false",
                "--out", dest, source)
        inspect_apk(dest, tools, signed=True)
        # Link only a verified file, atomically and without replacing an existing APK.
        os.link(dest, output)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", nargs="?", type=Path)
    modes = parser.add_mutually_exclusive_group()
    modes.add_argument("--legacy", action="store_true", help="Verify the previous signer (read-only)")
    modes.add_argument("--unsigned", action="store_true")
    modes.add_argument("--sign-to", type=Path)
    args = parser.parse_args()
    sdk = os.getenv("ANDROID_HOME") or os.getenv("ANDROID_SDK_ROOT")
    require(sdk, "Activate the Android SDK first")
    tools = Path(sdk) / "build-tools/37.0.0"
    if args.sign_to:
        require(args.apk is None, "Signing only accepts the local Gradle release output")
        sign(tools, args.sign_to)
    else:
        require(args.apk or args.unsigned, "Specify a signed APK to verify or use --unsigned")
        inspect_apk(args.apk or CANDIDATE, tools, signed=not args.unsigned, legacy=args.legacy)


if __name__ == "__main__":
    try:
        main()
    except ValueError as error:
        raise SystemExit(str(error)) from None
    except (OSError, zipfile.BadZipFile, struct.error):
        raise SystemExit("Check private file permissions, SDK tools and APK integrity") from None

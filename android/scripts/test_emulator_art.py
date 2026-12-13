#!/usr/bin/env python3
"""Exercise three context-free Android tests on an x86-64 emulator without installing or signing.

Run with the SDK and JDK activated and a running AVD. This uses the public
adb shell and ART. Activity tests need an actual installed application context.
"""

import argparse
import os
from pathlib import Path
import re
import secrets
import subprocess
import tempfile
import zipfile

ROOT = Path(__file__).resolve().parents[1]
OUTPUTS = ROOT / "app/build/intermediates"
DEX = OUTPUTS / "dex"
LIBS = OUTPUTS / "merged_native_libs/debug/mergeDebugNativeLibs/out/lib/x86_64"
TASKS = [f":app:merge{part}Dex{variant}" for variant in ("Debug", "DebugAndroidTest")
         for part in ("Project", "Ext", "Lib")] + [":app:mergeDebugNativeLibs"]


def run(*args, capture=False, timeout=1200):
    result = subprocess.run(args, check=True, cwd=ROOT, text=True, timeout=timeout,
                            stdout=subprocess.PIPE if capture else None)
    return result.stdout.strip() if capture else None


def build(sdk, dest, offline):
    gradle = ["./gradlew", "--no-configuration-cache", "--console=plain", "-PunlimitnowAbi=x86_64"]
    if offline:
        gradle.append("--offline")
    plan = run(*gradle, *TASKS, "--dry-run", capture=True)
    if re.search(r":app:\S*(?:[Ss]igning|[Ss]ign[A-Z]|install[A-Z])", plan):
        raise SystemExit("Unexpected signing or installation task in the DEX plan")
    run(*gradle, *TASKS)
    platform = sdk / "platforms/android-37.0/android.jar"
    run("javac", "--release", "17", "-classpath", platform, "-d", dest,
        ROOT / "scripts/device/EmulatorSmoke.java")
    run(sdk / "build-tools/37.0.0/d8", "--min-api", "35", "--lib", platform,
        "--output", dest / "runner.jar", dest / "EmulatorSmoke.class")
    files = [p for variant in ("debug", "debugAndroidTest") for p in sorted((DEX / variant).rglob("*.dex"))]
    for variant in ("Debug", "DebugAndroidTest"):
        if not any(f"mergeProjectDex{variant}" in p.parts for p in files):
            raise SystemExit(f"No {variant} test input found")
    with zipfile.ZipFile(dest / "suites.jar", "w") as jar:
        for i, path in enumerate(files, start=1):
            jar.write(path, "classes" + (str(i) if i > 1 else "") + ".dex")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True)
    parser.add_argument("--offline", action="store_true")
    args = parser.parse_args()
    if not re.fullmatch("emulator-[0-9]+", args.serial):
        parser.error("Use a local Android emulator serial")
    sdk = Path(os.environ["ANDROID_HOME"])
    adb = [sdk / "platform-tools/adb", "-s", args.serial]

    def prop(name):
        return run(*adb, "shell", "getprop", name, capture=True, timeout=60)

    if prop("ro.kernel.qemu") != "1" or prop("ro.product.cpu.abi") != "x86_64" or int(prop("ro.build.version.sdk")) < 36:
        raise SystemExit("Requires the x86_64 Android 16+ emulator")
    if "package:" not in run(*adb, "shell", "pm", "path", "com.android.shell", capture=True, timeout=90):
        raise SystemExit("Android package service is still starting")

    with tempfile.TemporaryDirectory() as tmp:
        local = Path(tmp)
        build(sdk, local, args.offline)
        target = "/data/local/tmp/unlimitnow-tests-" + secrets.token_hex(8)
        files = [local / "runner.jar", local / "suites.jar",
                 LIBS / "libopennow_nvst.so", LIBS / "libopennow_native.so"]
        run(*adb, "shell", "mkdir", target)
        try:
            run(*adb, "push", *files, target + "/")
            run(*adb, "shell", f"chmod 444 {target}/*.jar && chmod 555 {target}/*.so")
            run(*adb, "shell", f"CLASSPATH={target}/runner.jar app_process /system/bin EmulatorSmoke {target}",
                timeout=300)
        finally:
            # Only our four files in the unique, newly created scratch directory.
            subprocess.run([*adb, "shell", "rm", "-f", *(f"{target}/{p.name}" for p in files)], timeout=60)
            subprocess.run([*adb, "shell", "rmdir", target], timeout=60)


if __name__ == "__main__":
    main()

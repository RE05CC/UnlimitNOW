#!/usr/bin/env python3
"""Capture one local, read-only comparison endpoint through an authorized adb device."""
import argparse
import json
import re
import subprocess
import sys


def battery(text):
    empty = {"battery_pct": None, "battery_c": None, "plugged": None}
    if "updates stopped" in text.lower():
        return empty

    def field(key):
        values = re.findall(r"^\s*" + key + r":[ \t]*([^\s]+)[ \t]*$", text, re.MULTILINE | re.IGNORECASE)
        return values[0].lower() if len(values) == 1 else ""

    def integer(key):
        raw = field(key)
        if re.fullmatch(r"-?\d{1,6}", raw):
            return int(raw)
        return None

    if field("present") != "true":
        return empty
    level, scale = integer("level"), integer("scale")
    if level is not None and scale is not None and 0 <= level <= scale and scale > 0:
        empty["battery_pct"] = round(100 * level / scale, 2)
    tenths = integer("temperature")
    if tenths is not None and -400 <= tenths <= 1000:
        empty["battery_c"] = tenths / 10
    inputs = [field(kind + " powered") for kind in ("AC", "USB", "Wireless", "Dock")]
    if "true" in inputs or integer("status") == 2:
        empty["plugged"] = True
    elif inputs[:3] == ["false"] * 3 and inputs[3] in ("", "false"):
        empty["plugged"] = False
    return empty


def main_pss(text, package):
    # Isolate the main process. Multiple matches, totals for a different process
    # and vendor formats with no clear PSS field are all unknown.
    headers = list(re.finditer(r"\*\* MEMINFO in pid \d+ \[([^\]]+)] \*\*", text))
    segments = [text[h.end():headers[i + 1].start() if i + 1 < len(headers) else len(text)]
                for i, h in enumerate(headers) if h[1] == package]
    if len(segments) != 1:
        return None
    values = re.findall(r"^\s*TOTAL PSS:\s*([0-9]{1,9})(?=\s|$)", segments[0], re.MULTILINE)
    return int(values[0]) if len(values) == 1 and int(values[0]) > 0 else None


def snapshot(serial, package):
    if not re.fullmatch(r"[a-zA-Z0-9][a-zA-Z0-9._:-]{0,149}", serial):
        raise ValueError("invalid device selector")
    if not re.fullmatch(r"[A-Za-z]\w*(?:\.[A-Za-z]\w*)+", package, re.ASCII):
        raise ValueError("invalid application id")

    def query(*args):
        raw = subprocess.run(["adb", "-s", serial, "shell", *args], capture_output=True,
                             check=True, timeout=12).stdout
        return raw.decode(errors="replace").replace("\r", "")

    for prop in ("ro.kernel.qemu", "ro.boot.qemu"):
        if query("getprop", prop).strip() not in ("", "0"):
            raise ValueError("emulator or unknown platform")
    result = battery(query("dumpsys", "battery"))
    result["pss_kib"] = main_pss(query("dumpsys", "meminfo", "-s", package), package)
    if not any(v is not None for v in result.values()):
        raise ValueError("no supported fields")
    return result


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True)
    parser.add_argument("--package", required=True)
    args = parser.parse_args()
    try:
        print(json.dumps(snapshot(args.serial, args.package)))
    except (ValueError, OSError, subprocess.SubprocessError):
        print("No reading. Check the selected physical phone, adb authorization and package.", file=sys.stderr)
        return 2
    return 0


if __name__ == "__main__":
    sys.exit(main())

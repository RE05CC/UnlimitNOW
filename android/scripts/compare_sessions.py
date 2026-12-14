#!/usr/bin/env python3
"""Pair repeated phone runs under one protocol. Reads only local JSON, writes Markdown to stdout."""
import argparse
import json
import math
from pathlib import Path
import re
from statistics import fmean, median
import sys

CLIENTS = {
    "official": "GeForce NOW", "opennow": "OpenNOW",
    "baseline": "UnlimitNOW 2.8", "candidate": "Candidate",
}
CONTROL_LABELS = ("device", "os_build", "plan", "region", "game_scene", "network", "input", "display")
STATUSES = ("unmeasured", "completed", "failed", "partial")
SCHEMA = "unlimitnow.comparison/1"
SAMPLE_SCHEMA = "unlimitnow.measurements/1"
VERSION = re.compile(r"[0-9]{1,3}\.[0-9]{1,3}\.[0-9]{1,3}(?:-dev|-rc[0-9]{1,2})?")
# No free text from a session or a filename is echoed in the report.
METRICS = {
    "input_avg": "Input to light · mean ms",
    "input_p50": "Input to light · p50 ms",
    "input_p95": "Input to light · p95 ms",
    "input_p99": "Input to light · p99 ms",
    "change_fps": "Visible changes per second",
    "change_p95": "Visible interval · p95 ms",
    "change_p99": "Visible interval · p99 ms",
    "cold_start_ms": "Cold start to usable catalog · ms",
    "session_start_ms": "Play to controllable picture · ms",
    "recovery_ms": "Link restored to controllable picture · ms",
    "interruptions": "Unplanned interruptions",
    "battery_drop": "Battery drop · points",
    "battery_rise": "Battery temperature change · °C",
    "pss_mib": "Process PSS at end · MiB",
    "pss_change": "Process PSS change · MiB",
}
SCALARS = ("cold_start_ms", "session_start_ms", "recovery_ms", "interruptions")


def template():
    conditions = dict.fromkeys(CONTROL_LABELS)
    conditions.update(scenario=None, camera_fps=None, size=None, fps=None, codec=None,
                      ceiling_mbps=None, duration_s=None)
    runs = [
        dict(client=client, status="unmeasured", matched=False, duration_s=None,
             input_delay_frames=[], visible_change_frames=[], start=None, end=None,
             export=None, slot=0, **dict.fromkeys(SCALARS)) for client in CLIENTS
    ]
    versions = dict.fromkeys(CLIENTS)
    versions["baseline"] = "2.8.0"
    return dict(schema=SCHEMA, evidence="unfilled", versions=versions, conditions=conditions, blocks=[runs])


class InvalidTrial(ValueError):
    """Only fixed messages may be shown to the operator."""


def check(valid, why):
    if not valid:
        raise InvalidTrial(why)


def number(value, low=0, high=1e9, *, integer=False):
    valid = type(value) in (int, float) and (not integer or type(value) is int)
    check(valid and low <= value <= high and math.isfinite(value), "invalid numeric measurement")
    return value


def read_json(path, limit):
    def unique(pairs):
        result = dict(pairs)
        check(len(result) == len(pairs), "duplicate JSON field")
        return result

    def invalid(_):
        raise ValueError("non-finite JSON number")

    check(not path.is_symlink() and path.is_file(), "expected a regular JSON file")
    with path.open("rb") as stream:
        data = stream.read(limit + 1)
    check(len(data) <= limit, "JSON input exceeds size limit")
    result = json.loads(data, object_pairs_hook=unique, parse_constant=invalid)
    check(type(result) is dict, "expected JSON object")
    return result


def validate_conditions(c):
    check(type(c) is dict and c.keys() == template()["conditions"].keys(), "check conditions against template")
    for field in CONTROL_LABELS:
        label = c[field]
        check(type(label) is str and re.fullmatch(r"[a-zA-Z0-9._-]{1,48}", label),
              "supply an opaque test label for " + field)
    check(c["scenario"] in ("steady", "handoff", "interruption", "extended"), "unsupported scenario")
    check(c["codec"] in ("H264", "H265", "AV1"), "missing or unsupported codec")
    check(re.fullmatch(r"[1-9][0-9]{1,4}x[1-9][0-9]{1,4}", c["size"] or ""), "invalid width and height")
    number(c["duration_s"], 1, 86400)
    number(c["fps"], 1, 360, integer=True)
    number(c["ceiling_mbps"], 1, 1000)
    if c["camera_fps"] is not None:
        number(c["camera_fps"], 2 * c["fps"], 100000)


def ranks(values, multiply, prefix):
    # Use the nearest rank and suppress p95/p99 without even one tail observation.
    ordered = sorted(v * multiply for v in values)
    result = {}
    for p in (50, 95, 99):
        if len(ordered) * (100 - p) >= 100:
            result[f"{prefix}_p{p}"] = ordered[(len(ordered) * p + 99) // 100 - 1]
    return result


def external(run, controls):
    seconds = number(run["duration_s"], 0, 86400)
    out = {}
    inputs = run["input_delay_frames"]
    changes = run["visible_change_frames"]
    for series in (inputs, changes):
        check(type(series) is list and len(series) <= 100000, "invalid camera series")
        for frame in series:
            number(frame, 0, 10**10, integer=True)
    if inputs or changes:
        rate = number(controls["camera_fps"], 2 * controls["fps"], 100000)
        check(max(inputs + changes) <= rate * seconds, "camera index exceeds run duration")
        ms = 1000 / rate
        if inputs:
            out["input_avg"] = fmean(inputs) * ms
            out.update(ranks(inputs, ms, "input"))
        if changes:
            gaps = [b - a for a, b in zip(changes, changes[1:])]
            check(gaps and min(gaps) > 0, "visible change frame numbers must increase")
            out.update(ranks(gaps, ms, "change"))
            out["change_fps"] = rate / fmean(gaps)
    for key in SCALARS:
        if run[key] is not None:
            out[key] = number(run[key], integer=key == "interruptions")
    if "recovery_ms" in out:
        check(controls["scenario"] in ("handoff", "interruption"), "recovery needs an interruption scenario")
    start, end = run["start"], run["end"]
    for reading in (start, end):
        if reading is None:
            continue
        check(type(reading) is dict and set(reading) <= {"battery_pct", "battery_c", "plugged", "pss_kib"},
              "invalid device reading")
        for name, low, high in (("battery_pct", 0, 100), ("battery_c", -40, 100), ("pss_kib", 1, 10**9)):
            if reading.get(name) is not None:
                number(reading[name], low, high)
        check(reading.get("plugged") is None or type(reading.get("plugged")) is bool, "invalid power state")
    if end and end.get("pss_kib") is not None:
        out["pss_mib"] = end["pss_kib"] / 1024
        if start and start.get("pss_kib") is not None:
            out["pss_change"] = out["pss_mib"] - start["pss_kib"] / 1024
    if start and end and start.get("plugged") is False and end.get("plugged") is False:
        if None not in (start.get("battery_c"), end.get("battery_c")):
            out["battery_rise"] = end["battery_c"] - start["battery_c"]
        if None not in (start.get("battery_pct"), end.get("battery_pct")):
            drop = start["battery_pct"] - end["battery_pct"]
            if drop >= 0 and seconds >= 1800:
                out["battery_drop"] = drop
    return out


def value(x):
    if x is None:
        return "—"
    return f"{number(x, -1e9, 1e18):.2f}".rstrip("0").rstrip(".")


def measure_export(folder, run, controls, seen, expected_version):
    name, slot = run["export"], number(run["slot"], 0, 1, integer=True)
    check(type(name) is str and re.fullmatch(r"[A-Za-z0-9][A-Za-z0-9._ -]{0,100}\.json", name),
          "put the measurement JSON next to the manifest")
    check(run["client"] in ("candidate", "baseline"), "export can only describe UnlimitNOW")
    check((name, slot) not in seen, "session slot reused in multiple trials")
    seen.add((name, slot))
    export = read_json(folder / name, 64 * 1024)
    rows = export.get("sessions")
    check(export.get("schema") == SAMPLE_SCHEMA and type(rows) is list and slot < len(rows) <= 2,
          "unknown measurement schema or missing session slot")
    row = rows[slot]
    version = row.get("version")
    check(type(version) is str and VERSION.fullmatch(version), "unknown exported version")
    check(version == expected_version, "export does not match the declared version")
    expected = {key: controls[key] for key in ("size", "codec", "fps", "ceiling_mbps")}
    observed = row["observed"]
    video = row.get("video", {})
    size = observed["sizes"]
    codecs = observed["codecs"]
    agrees = (row.get("outcome") == "stopped" and row["requested"] == expected
              and size == [controls["size"]] and codecs == [controls["codec"]]
              and video.get("initial_target_fps") == controls["fps"]
              and len(observed["transports"]) == 1
              and abs(number(row["elapsed_ms"]) - 1000 * run["duration_s"]) <= controls["duration_s"] * 50)
    surface = row.get("media_codec_surface", {})
    ms = number(row["elapsed_ms"])
    timing = number(surface.get("observed_ns", 0), 0, 1e15) / 1e6
    decode = number(video.get("decode_coverage_ms", 0))
    # A timeline with repeated intervals is unsafe to compare.
    agrees &= max(timing, decode) <= ms * 1.05 + 100
    parts = [f"UnlimitNOW {version}", "profile and duration agree" if agrees else "unmatched or incomplete"]
    for field, label in (("webrtc_rtt", "WebRTC RTT"), ("nvst_probe_rtt", "NVST probe RTT")):
        if field in row:
            rtt = row[field]
            def rank(key):
                return value(rtt[key]) if rtt[key] is not None else ">4000"
            parts.append(f"{label} mean / p50 / p95 / p99 in ms " +
                         " / ".join([value(rtt["mean_ms"]), rank("median_ms"), rank("p95_ms"), rank("p99_ms")])
                         + f" ({value(rtt['samples'])} samples)")
    parts.append(f"active decode {value(video.get('active_decoded_fps'))} FPS over {value(decode)} ms")
    if surface:
        def upper(key):
            return value(surface[key]) if surface[key] is not None else ">250"
        parts.append(f"surface {value(surface['average_fps'])} FPS over {value(timing)} ms"
                     f" with p95 / p99 upper bins {upper('p95_upper_ms')} / {upper('p99_upper_ms')} ms")
    parts.append(f"receiver drops {value(row.get('receiver_dropped_frames'))}")
    parts.append(f"freezes {value(row.get('receiver_freezes'))}")
    parts.append(f"WebRTC loss {value(row.get('webrtc_packet_loss_pct'))} %")
    parts.append(f"recovery attempts {value(row.get('recovery_attempts'))}")
    return agrees, " · ".join(parts)


def compare(data, folder):
    check(data.get("schema") == SCHEMA, "unknown comparison schema")
    evidence = data.get("evidence")
    check(evidence in ("physical", "synthetic"), "set evidence to physical or synthetic after collecting data")
    versions = data["versions"]
    check(type(versions) is dict and versions.keys() == CLIENTS.keys(), "supply the four build slots")
    check(versions["baseline"] == "2.8.0", "baseline must be 2.8.0")
    controls = data["conditions"]
    validate_conditions(controls)
    blocks = data["blocks"]
    check(type(blocks) is list and 1 <= len(blocks) <= 100, "need 1–100 blocks")
    title = ("Synthetic fixtures only" if evidence == "synthetic"
             else "User-supplied physical readings · provenance unverified")
    lines = ["# Phone comparison", "", "**" + title + "**", "",
             "One row per run in acquisition order. Unconfirmed settings, non-completion and durations "
             "outside ±5% exclude a run from pairs. A dash means unavailable.", ""]
    paired = {client: {key: [] for key in METRICS} for client in CLIENTS if client != "candidate"}
    expected = template()["blocks"][0][0].keys()
    supplemental, seen, results = [], set(), []
    for index, block in enumerate(blocks, 1):
        check(type(block) is list and len(block) == len(CLIENTS), "each block needs four client slots")
        valid, all_runs = {}, {}
        for run in block:
            check(type(run) is dict and run.keys() == expected, "check run fields against template")
            client, status = run["client"], run["status"]
            check(client in CLIENTS and client not in all_runs, "missing or repeated client")
            check(type(run["matched"]) is bool and status in STATUSES, "invalid confirmation or status")
            stats, eligible = {}, False
            if status != "unmeasured":
                build = versions[client]
                check(type(build) is str and re.fullmatch(r"[a-zA-Z0-9._-]{1,48}", build), "set the measured app version")
                if client == "candidate":
                    check(VERSION.fullmatch(build) and build != versions["baseline"], "set the candidate version")
                stats = external(run, controls)
                eligible = (status == "completed" and run["matched"]
                            and abs(run["duration_s"] / controls["duration_s"] - 1) <= .05000001)
                if run["export"] is not None:
                    agrees, detail = measure_export(folder, run, controls, seen, build)
                    eligible &= agrees
                    supplemental.append(f"- Block {index} · {CLIENTS[client]} · {detail}")
            else:
                blank = template()["blocks"][0][list(CLIENTS).index(client)]
                check(run == blank, "unmeasured slots must be empty")
            all_runs[client] = stats
            if eligible:
                valid[client] = stats
            results.append((index, client, status, eligible, stats, run))
        if "candidate" in valid:
            for control, metrics in paired.items():
                if control not in valid:
                    continue
                for key in valid[control].keys() & valid["candidate"].keys() & metrics.keys():
                    metrics[key].append(valid["candidate"][key] - valid[control][key])
    lines += ["| Block | App | End | Eligible | Seconds | Input samples | Visible intervals |",
              "|---:|---|---|---|---:|---:|---:|"]
    for index, client, status, eligible, stats, run in results:
        lines.append(f"| {index} | {CLIENTS[client]} | {status} | {'yes' if eligible else 'no'} | "
                     f"{value(run['duration_s'])} | {len(run['input_delay_frames'])} | "
                     f"{max(len(run['visible_change_frames']) - 1, 0)} |")
    for i in range(len(blocks)):
        rows = results[len(CLIENTS) * i:len(CLIENTS) * (i + 1)]
        by_app = {row[1]: row[4] for row in rows}
        lines += ["", f"## Block {i + 1} · external measurements", "",
                  "| Reading | " + " | ".join(CLIENTS.values()) + " |", "|---|---:|---:|---:|---:|"]
        for key, label in METRICS.items():
            values = [by_app[app].get(key) for app in CLIENTS]
            if any(v is not None for v in values):
                lines.append(f"| {label} | " + " | ".join(map(value, values)) + " |")
    lines += ["", "## Matched differences", "",
              "Median of within-block candidate minus reference, in the original units. Parentheses give "
              "the paired count. Each block has equal weight. These are descriptive differences.",
              "", "| Reading | " + " | ".join(CLIENTS[client] for client in paired) + " |",
              "|---|---:|---:|---:|"]
    found = False
    for key, label in METRICS.items():
        pairs = [data[key] for data in paired.values()]
        if any(pairs):
            found = True
            lines.append(f"| {label} | " + " | ".join(
                f"{value(median(p))} ({len(p)})" if p else "—" for p in pairs
            ) + " |")
    if not found:
        lines += ["", "No comparable pairs."]
    lines += ["", "Nearest ranks require ≥20 observations for p95 and ≥100 for p99. "
              "Visible changes count distinct pictures in the motion scene. A missing camera sample "
              "cannot identify where a frame was lost. Battery drop requires ≥30 minutes and unplugged endpoints."]
    if supplemental:
        lines += ["", "## App-only observations", "",
                  "Separate from camera and OS measurements. Network RTT measures a round trip. "
                  "Surface timing covers reported decoder output only.", "", *supplemental]
    return "\n".join(lines) + "\n"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    choice = parser.add_mutually_exclusive_group(required=True)
    choice.add_argument("--template", action="store_true")
    choice.add_argument("--input", type=Path, metavar="MANIFEST.json")
    args = parser.parse_args()
    if args.template:
        print(json.dumps(template(), indent=2))
        return 0
    try:
        report = compare(read_json(args.input, 16 * 1024 * 1024), args.input.parent)
    except InvalidTrial as error:
        print(f"Check the measurements. {error}.", file=sys.stderr)
        return 2
    except (KeyError, TypeError, ValueError, OSError, AttributeError, RecursionError, OverflowError):
        # Parsing and path errors could contain private content. Never echo them.
        print("Invalid or incomplete measurements. Check the manifest, file locations and protocol.", file=sys.stderr)
        return 2
    print(report, end="")
    return 0


if __name__ == "__main__":
    sys.exit(main())

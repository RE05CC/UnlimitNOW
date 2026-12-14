"""Synthetic data only. Never use fixture results as a client comparison."""
from copy import deepcopy
import json
from pathlib import Path
import subprocess
import sys
from tempfile import TemporaryDirectory
import unittest

import compare_sessions as qa

FIXTURE = Path(__file__).resolve().parents[1] / "app/src/test/resources/measurements/synthetic-v1.json"


def protocol():
    data = qa.template()
    data["evidence"] = "synthetic"
    data["versions"].update(official="example", opennow="reference", candidate="3.2.0-dev")
    data["conditions"].update({key: "label-A" for key in qa.CONTROL_LABELS})
    data["conditions"].update(scenario="steady", camera_fps=240, size="1920x1080",
                              fps=120, codec="H265", ceiling_mbps=45, duration_s=60)
    return data


def fill(data, client, **overrides):
    run = next(r for r in data["blocks"][-1] if r["client"] == client)
    run.update(status="completed", matched=True, duration_s=data["conditions"]["duration_s"])
    run.update(overrides)
    return run


class CompareSessionsTests(unittest.TestCase):
    def setUp(self):
        directory = TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.folder = Path(directory.name)
        self.data = protocol()
        self.conditions = self.data["conditions"]

    def render(self):
        return qa.compare(self.data, self.folder)

    def test_blank_manifest_cannot_be_cited_as_a_trial(self):
        with self.assertRaises(qa.InvalidTrial):
            qa.compare(qa.template(), self.folder)
        self.assertIn("No comparable pairs", self.render())

    def test_camera_readings_require_supported_rate_and_order(self):
        run = fill(self.data, "official", visible_change_frames=[10, 11, 11])
        with self.assertRaises(qa.InvalidTrial):
            self.render()
        run["visible_change_frames"] = [0, 1, 10]
        for rate in (None, 120, 239):
            self.conditions["camera_fps"] = rate
            with self.assertRaises(qa.InvalidTrial):
                self.render()
        self.conditions["camera_fps"] = 240
        run["visible_change_frames"] = [0, 14600]
        with self.assertRaises(qa.InvalidTrial):
            self.render()

    def test_raw_camera_frames_yield_exact_nearest_ranks(self):
        run = fill(self.data, "candidate", input_delay_frames=[4] * 94 + [6] * 4 + [12, 18],
                   visible_change_frames=list(range(0, 202, 2)))
        stats = qa.external(run, self.conditions)
        self.assertAlmostEqual(1000 / 60, stats["input_p50"])
        self.assertEqual(25, stats["input_p95"])
        self.assertEqual(50, stats["input_p99"])
        self.assertEqual(120.0, stats["change_fps"])
        self.assertAlmostEqual(1000 / 120, stats["change_p95"])
        self.assertIn("Synthetic fixtures only", self.render())

    def test_undersampled_tails_remain_unknown(self):
        for count, p95, p99 in ((19, False, False), (20, True, False), (99, True, False), (100, True, True)):
            stats = qa.external(fill(self.data, "candidate", input_delay_frames=[0] * count), self.conditions)
            self.assertEqual(p95, "input_p95" in stats)
            self.assertEqual(p99, "input_p99" in stats)
            self.assertEqual(0, stats["input_avg"])

    def test_uses_median_of_paired_effects_not_pooled_samples(self):
        for i, (a, b) in enumerate(((15, 10), (100, 60), (11, 18))):
            if i:
                self.data["blocks"].append(deepcopy(qa.template()["blocks"][0]))
            fill(self.data, "baseline", cold_start_ms=a)
            fill(self.data, "candidate", cold_start_ms=b)
            self.data["blocks"][-1].reverse()
        output = self.render()
        self.assertIn("Cold start to usable catalog · ms | — | — | -5 (3)", output)

    def test_failed_partial_unmatched_or_truncated_trials_are_visible_but_unpaired(self):
        fill(self.data, "opennow", cold_start_ms=40)
        for change in (dict(status="failed"), dict(status="partial"), dict(matched=False), dict(duration_s=56)):
            fill(self.data, "candidate", cold_start_ms=80, **change)
            output = self.render()
            self.assertIn("No comparable pairs", output)
            self.assertIn("| — | 40 | — | 80 |", output)

    def test_disabled_metrics_and_bad_numbers_never_become_zero(self):
        for bad in (-1, True, "30", float("nan"), float("inf")):
            fill(self.data, "candidate", session_start_ms=bad)
            with self.assertRaises(qa.InvalidTrial):
                self.render()
        fill(self.data, "candidate", session_start_ms=None, recovery_ms=230)
        with self.assertRaises(qa.InvalidTrial):
            self.render()

    def test_battery_requires_unplugged_long_runs_and_memory_uses_mib(self):
        run = fill(self.data, "candidate", start=dict(battery_pct=85, battery_c=31, pss_kib=102400, plugged=False),
                   end=dict(battery_pct=80, battery_c=34, pss_kib=105472, plugged=False))
        stats = qa.external(run, self.conditions)
        self.assertEqual(3, stats["pss_change"])
        self.assertNotIn("battery_drop", stats)
        run["duration_s"] = 1800
        self.assertEqual(5, qa.external(run, self.conditions)["battery_drop"])
        run["start"]["plugged"] = True
        self.assertNotIn("battery_drop", qa.external(run, self.conditions))
        self.assertNotIn("battery_rise", qa.external(run, self.conditions))

    def test_export_generated_by_android_stays_separate_from_camera_data(self):
        fill(self.data, "candidate", export=FIXTURE.name)
        report = qa.compare(self.data, FIXTURE.parent)
        self.assertIn("profile and duration agree", report)
        self.assertIn("WebRTC RTT mean / p50 / p95 / p99 in ms 12 / 12 / 14 / 14", report)
        self.assertIn("active decode 120 FPS", report)
        self.assertIn("No comparable pairs", report)
        self.assertNotIn("Input to light", report)

    def test_delivery_changes_and_incomplete_measurements_exclude_comparison(self):
        path = self.folder / "readings.json"
        fill(self.data, "candidate", export=path.name, interruptions=0)
        fill(self.data, "official", interruptions=0)
        for kind in ("resolution", "codec", "outcome", "target", "duration", "coverage"):
            export = json.loads(FIXTURE.read_text())
            session = export["sessions"][0]
            if kind == "resolution":
                session["observed"]["sizes"].append("1280x720")
            elif kind == "codec":
                session["observed"]["codecs"] = []
            elif kind == "outcome":
                session["outcome"] = "partial"
            elif kind == "target":
                session["video"]["initial_target_fps"] = 60
            elif kind == "duration":
                session["elapsed_ms"] = 50000
            else:
                session["media_codec_surface"]["observed_ns"] = 120000000000
            path.write_text(json.dumps(export))
            self.assertIn("No comparable pairs", self.render())

    def test_mixed_builds_and_session_reuse_are_rejected(self):
        fill(self.data, "candidate", export=FIXTURE.name)
        self.data["versions"]["candidate"] = "3.1.0-dev"
        with self.assertRaises(qa.InvalidTrial):
            qa.compare(self.data, FIXTURE.parent)
        self.data["versions"]["candidate"] = "3.2.0-dev"
        self.data["blocks"].append(deepcopy(self.data["blocks"][0]))
        with self.assertRaises(qa.InvalidTrial):
            qa.compare(self.data, FIXTURE.parent)

    def test_refuses_ambiguous_clients_and_json(self):
        self.data["blocks"][0][2]["client"] = "official"
        with self.assertRaises(qa.InvalidTrial):
            self.render()
        path = self.folder / "duplicate.json"
        path.write_text('{"fps":30,"fps":120}')
        with self.assertRaises(qa.InvalidTrial):
            qa.read_json(path, 1024)

    def test_only_sibling_files_and_no_symlinks(self):
        for name in ("../trial.json", "/trial.json", "https://example.invalid/qa.json"):
            fill(self.data, "candidate", export=name)
            with self.assertRaises(qa.InvalidTrial):
                self.render()
        (self.folder / "linked.json").symlink_to(FIXTURE)
        fill(self.data, "candidate", export="linked.json")
        with self.assertRaises(qa.InvalidTrial):
            self.render()

    def test_invalid_private_fields_never_appear_in_cli_errors(self):
        path = self.folder / "data.json"
        fill(self.data, "candidate", export="private-identifier.json")
        path.write_text(json.dumps(self.data))
        result = subprocess.run([sys.executable, "-B", qa.__file__, "--input", str(path)], text=True,
                                capture_output=True, check=False)
        self.assertEqual(2, result.returncode)
        self.assertEqual("", result.stdout)
        self.assertNotIn("private-identifier", result.stderr)
        self.assertNotIn("Traceback", result.stderr)


if __name__ == "__main__":
    unittest.main()

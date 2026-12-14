import subprocess
import unittest
from unittest.mock import patch

import device_reading as qa


BATTERY = """Current Battery Service state:
  AC powered: false
  USB powered: false
  Wireless powered: false
  status: 3
  present: true
  level: 162
  scale: 200
  temperature: 359
  arbitrary value: private
"""
PACKAGE = "io.github.re05cc.unlimitnow"
PROCESS = f"""
** MEMINFO in pid 124 [{PACKAGE}] **
 App Summary
        TOTAL PSS:   231424     TOTAL RSS:   341222      TOTAL SWAP PSS: 0
"""
SERVICE = f"""
** MEMINFO in pid 456 [{PACKAGE}:aux] **
        TOTAL PSS:   1234     TOTAL RSS:   1980
"""


class DeviceReadingTest(unittest.TestCase):
    def test_battery_scales_and_charging_sources(self):
        self.assertEqual({"battery_pct": 81, "battery_c": 35.9, "plugged": False}, qa.battery(BATTERY))
        self.assertTrue(qa.battery(BATTERY.replace("USB powered: false", "USB powered: true"))["plugged"])
        self.assertTrue(qa.battery(BATTERY + "  Dock powered: true\n")["plugged"])
        self.assertTrue(qa.battery(BATTERY.replace("status: 3", "status: 2"))["plugged"])

    def test_unknown_simulated_and_duplicate_battery_values(self):
        for raw in ("", "UPDATES STOPPED\n" + BATTERY, BATTERY.replace("present: true", "present: false")):
            self.assertEqual([None] * 3, list(qa.battery(raw).values()))
        self.assertIsNone(qa.battery(BATTERY + "  temperature: 349\n")["battery_c"])
        self.assertIsNone(qa.battery(BATTERY.replace("USB powered", "No field"))["plugged"])
        self.assertIsNone(qa.battery(BATTERY.replace("scale: 200", "scale: 0"))["battery_pct"])

    def test_pss_is_main_process_only_and_ambiguous_is_missing(self):
        self.assertEqual(231424, qa.main_pss(PROCESS + SERVICE, PACKAGE))
        self.assertEqual(231424, qa.main_pss(SERVICE + PROCESS, PACKAGE))
        for raw in (PROCESS + PROCESS, SERVICE, PROCESS.replace("TOTAL PSS", "TOTAL RSS"),
                    PROCESS.replace("231424", "231,424"), "Permission Denial"):
            self.assertIsNone(qa.main_pss(raw, PACKAGE))

    @patch("device_reading.subprocess.run")
    def test_no_writes_or_collection_of_uncurated_identifiers(self, command):
        command.side_effect = [subprocess.CompletedProcess([], 0, output.encode())
                               for output in ("", "0", BATTERY, PROCESS)]
        fields = qa.snapshot("phone", PACKAGE)
        self.assertEqual(fields, {"battery_pct": 81, "battery_c": 35.9, "plugged": False, "pss_kib": 231424})
        self.assertEqual([call.args[0][4:] for call in command.call_args_list], [
            ["getprop", "ro.kernel.qemu"], ["getprop", "ro.boot.qemu"],
            ["dumpsys", "battery"], ["dumpsys", "meminfo", "-s", PACKAGE],
        ])

    @patch("device_reading.subprocess.run")
    def test_rejects_emulators_and_bad_identifiers(self, command):
        for serial, package in (("phone", "-a"), ("usb", "bad package"), ("--help", PACKAGE)):
            with self.assertRaises(ValueError):
                qa.snapshot(serial, package)
        command.assert_not_called()
        command.return_value = subprocess.CompletedProcess([], 0, b"1\n")
        with self.assertRaises(ValueError):
            qa.snapshot("emulator-5554", PACKAGE)
        self.assertEqual(command.call_count, 1)


if __name__ == "__main__":
    unittest.main()

"""Offline fixture checks. Never creates a private key or signs an APK."""
import os
from pathlib import Path
import struct
import tempfile
import unittest
from unittest.mock import patch
from xml.etree import ElementTree

import audit_dependencies as audit
import release_identity as identity


class AppDataChecks(unittest.TestCase):
    def test_credentials_are_excluded_from_backup_and_device_transfer(self):
        main = Path(__file__).resolve().parents[1] / "app/src/main"
        android = "{http://schemas.android.com/apk/res/android}"
        app = ElementTree.parse(main / "AndroidManifest.xml").find("application")
        self.assertEqual("false", app.get(android + "allowBackup"))
        self.assertEqual("false", app.get(android + "fullBackupContent"))
        rules = app.get(android + "dataExtractionRules")
        self.assertEqual("@xml/data_extraction_rules", rules)
        policy = ElementTree.parse(main / "res/xml/data_extraction_rules.xml")
        domains = {"root", "file", "database", "sharedpref", "external",
                   "device_root", "device_file", "device_database", "device_sharedpref"}
        for kind in ("cloud-backup", "device-transfer"):
            with self.subTest(kind=kind):
                section = policy.find(kind)
                self.assertIsNotNone(section)
                self.assertFalse(section.findall("include"))
                excluded = {e.get("domain") for e in section.findall("exclude") if e.get("path") == "."}
                self.assertEqual(domains, excluded)

    def test_release_network_policy_trusts_system_issuers_and_limits_http_to_loopback(self):
        main = Path(__file__).resolve().parents[1] / "app/src/main"
        app = ElementTree.parse(main / "AndroidManifest.xml").find("application")
        self.assertEqual("@xml/network_security_config",
                         app.get("{http://schemas.android.com/apk/res/android}networkSecurityConfig"))
        policy = ElementTree.parse(main / "res/xml/network_security_config.xml")
        self.assertEqual("false", policy.find("base-config").get("cleartextTrafficPermitted"))
        self.assertEqual(["system"], [c.get("src") for c in policy.findall("base-config//certificates")])
        for entry in policy.findall("domain-config"):
            self.assertFalse(entry.findall(".//certificates"))
        hosts = policy.findall(".//domain-config[@cleartextTrafficPermitted='true']/domain")
        self.assertEqual({"localhost", "127.0.0.1"}, {host.text for host in hosts})
        self.assertTrue(all(host.get("includeSubdomains") == "false" for host in hosts))


class DependencyChecks(unittest.TestCase):
    def test_gradle_uses_final_versions_without_constraints(self):
        report = """
+--- org.example:a:1.2 -> 2.0
|    +--- org.example:b:1.0 (c)
|    +--- org.example:c -> 2.4 (*)
|    +--- old.name:d:1.1 -> org.example:d:2.1
"""
        self.assertEqual({"org.example:a": {"2.0"}, "org.example:c": {"2.4"},
                          "org.example:d": {"2.1"}}, audit.maven_components(report))

    def test_unresolved_or_empty_report_cannot_pass(self):
        for report in ("", "+--- org.example:a:1 FAILED"):
            with self.assertRaises(ValueError):
                audit.maven_components(report)

    def test_native_components_distinguish_versions_and_exclude_path_crates(self):
        result = audit.rust_components("aes v0.8.4\naes v0.9.4 (*)\nlocal v1.2.3 (/app)")
        self.assertEqual({"aes": {"0.8.4", "0.9.4"}}, result)

    def test_exclusive_and_inclusive_ranges_and_exact_versions(self):
        data = {"ranges": [{"type": "SEMVER", "events": [
            {"introduced": "0"}, {"fixed": "1.0"}, {"introduced": "2"}, {"last_affected": "3.5"}
        ]}], "versions": ["5.0"]}
        for version in ("0.9", "2.0", "3.5", "5.0"):
            self.assertEqual("match", audit.affected(data, version))
        for version in ("1.0", "1.9", "3.5.1"):
            self.assertIsNone(audit.affected(data, version))

    def test_ambiguous_records_require_manual_review(self):
        self.assertEqual("review", audit.affected({}, "1.2.3"))


class SigningChecks(unittest.TestCase):
    def test_certificate_and_both_schemes_required(self):
        report = ("Number of signers: 1\nVerified using v2 scheme (test): true\n"
                  "Verified using v3 scheme (test): true\n"
                  f"Signer #1 certificate SHA-256 digest: {identity.CERT_SHA256}\n")
        identity.inspect_signature(report)
        for wrong in (report.replace("1\n", "2\n"), report.replace("true", "false", 1),
                      report.replace(identity.CERT_SHA256, "0" * 64), report.replace("v3", "v1"),
                      report + "Signer #2 certificate SHA-256 digest: abcd\n"):
            with self.assertRaises(ValueError):
                identity.inspect_signature(wrong)

    def test_legacy_signer_must_be_explicit_and_cannot_replace_current_identity(self):
        report = ("Number of signers: 1\nVerified using v2 scheme (test): true\n"
                  "Verified using v3 scheme (test): true\n"
                  f"Signer #1 certificate SHA-256 digest: {identity.LEGACY_CERT_SHA256}\n")
        identity.inspect_signature(report, legacy=True)
        with self.assertRaisesRegex(ValueError, "identity mismatch"):
            identity.inspect_signature(report)
        with self.assertRaisesRegex(ValueError, "identity mismatch"):
            identity.inspect_signature(report.replace(identity.LEGACY_CERT_SHA256, identity.CERT_SHA256),
                                       legacy=True)

    def test_signing_refuses_shared_directory_and_existing_destination(self):
        with tempfile.TemporaryDirectory() as folder:
            output = Path(folder) / "release.apk"
            output.touch()
            with self.assertRaisesRegex(ValueError, "Destination must be new"):
                identity.sign(Path("tools"), output)
            output.unlink()
            output.parent.chmod(0o755)
            with self.assertRaisesRegex(ValueError, "private output directory"):
                identity.sign(Path("tools"), output)

    def test_private_material_must_be_outside_source_tree_and_owner_only(self):
        with tempfile.TemporaryDirectory() as folder:
            fixture = Path(folder) / "empty"
            fixture.touch(mode=0o600)
            with patch.dict(os.environ, {"PRIVATE_FIXTURE": str(fixture)}):
                self.assertEqual(fixture.resolve(), identity.private_file("PRIVATE_FIXTURE"))
                with patch.object(identity, "REPO", fixture.parent.resolve()):
                    with self.assertRaises(ValueError):
                        identity.private_file("PRIVATE_FIXTURE")
                fixture.chmod(0o644)
                with self.assertRaises(ValueError):
                    identity.private_file("PRIVATE_FIXTURE")

    def test_wrong_cert_stops_before_reading_or_signing_build(self):
        with patch.object(identity, "private_file", return_value=Path("empty")), \
                patch.object(identity, "execute", return_value=b"not a certificate") as run:
            with tempfile.TemporaryDirectory() as folder:
                output = Path(folder) / "unused.apk"
                with self.assertRaisesRegex(ValueError, "Wrong key"):
                    identity.sign(Path("tools"), output)
                self.assertFalse(output.exists())
            self.assertEqual(["keytool"], [call.args[0] for call in run.call_args_list])

    def test_native_page_size_and_abi(self):
        blob = bytearray(120)
        blob[:6] = b"\x7fELF\x02\x01"
        struct.pack_into("<H", blob, 18, 183)
        struct.pack_into("<Q", blob, 32, 64)
        struct.pack_into("<HH", blob, 54, 56, 1)
        struct.pack_into("<II6Q", blob, 64, 1, 0, 0, 0, 0, 0, 0, 16384)
        identity.inspect_elf(blob)
        for offset, value in ((18, 62), (64, 3), (80, 4096), (112, 4096), (112, 24576)):
            bad = blob.copy()
            struct.pack_into("<H", bad, offset, value)
            with self.assertRaises(ValueError):
                identity.inspect_elf(bad)


if __name__ == "__main__":
    unittest.main()

"""Offline checks for translated Android format arguments."""
import unittest

from check_translations import FORMAT


class TranslationFormats(unittest.TestCase):
    def test_percentages_in_prose_are_not_arguments(self):
        for text in ("100% per core", "95% of samples", "100 % des mesures", "95% der Werte"):
            self.assertEqual([], FORMAT.findall(text))

    def test_arguments_and_escaped_percentages_still_count(self):
        self.assertEqual(
            ["%1$d", "%%", "%2$02d", "%1$ d", "%.2f", "%s", "%d"],
            FORMAT.findall("%1$d%% · %2$02d · %1$ d · %.2f · %s · %d"),
        )

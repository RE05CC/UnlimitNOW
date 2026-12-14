"""Offline checks for translated Android format arguments."""
from io import StringIO
import unittest

from check_translations import FORMAT, read_resources


class TranslationFormats(unittest.TestCase):
    def test_percentages_in_prose_are_not_arguments(self):
        for text in ("100% per core", "95% of samples", "100 % des mesures", "95% der Werte"):
            self.assertEqual([], FORMAT.findall(text))

    def test_arguments_and_escaped_percentages_still_count(self):
        self.assertEqual(
            ["%1$d", "%%", "%2$02d", "%1$ d", "%.2f", "%s", "%d"],
            FORMAT.findall("%1$d%% · %2$02d · %1$ d · %.2f · %s · %d"),
        )

    def test_resource_aliases_count_and_cannot_hide_duplicates(self):
        alias = '<item name="clear" type="string">@string/clear_action</item>'
        values = read_resources(StringIO(f'<resources>{alias}<item name="accent" type="color">#fff</item></resources>'))
        self.assertEqual(["clear"], list(values))
        self.assertEqual("string", values["clear"].tag)
        with self.assertRaisesRegex(ValueError, "duplicate resource clear"):
            read_resources(StringIO(f'<resources>{alias}<string name="clear">Clear</string></resources>'))

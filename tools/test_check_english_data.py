"""The English-data checker must fail on an empty or Persian English field."""
from __future__ import annotations

import json
import tempfile
import unittest
from pathlib import Path
from unittest import mock

import check_english_data as checker


class CheckEnglishDataTest(unittest.TestCase):
    def test_persian_english_name_fails(self):
        self.assertTrue(checker.bad_en(""))
        self.assertTrue(checker.bad_en("تجریش"))
        self.assertFalse(checker.bad_en("Tajrish"))

    def test_missing_guide_english_fails(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            guide = root / "attractions.json"
            stories = root / "stories.json"
            guide.write_text(json.dumps({"places": [{"n": "x", "nEn": ""}], "facilities": []}), encoding="utf-8")
            stories.write_text(json.dumps({"stories": []}), encoding="utf-8")
            aliases = root / "aliases.csv"
            aliases.write_text("id,alias,note\n", encoding="utf-8")
            with mock.patch.object(checker, "GUIDE", guide), mock.patch.object(checker, "STORIES", stories), \
                    mock.patch.object(checker, "STATIONS", []), mock.patch.object(checker, "ROUTES", []), \
                    mock.patch.object(checker, "ALIASES", aliases), mock.patch.object(checker, "ASSET_ALIASES", aliases):
                self.assertEqual(1, checker.main())


if __name__ == "__main__":
    unittest.main()

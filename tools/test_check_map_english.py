"""The map English checker must fail when a packed label is missing or Persian."""
from __future__ import annotations

import unittest

import check_map_english as checker


class CheckMapEnglishTest(unittest.TestCase):
    def test_persian_english_is_rejected(self):
        self.assertTrue(bool(checker.PERSIAN.search("تجریش")))
        self.assertFalse(bool(checker.PERSIAN.search("Tajrish")))

    def test_current_maps_are_complete(self):
        self.assertEqual(0, checker.main())


if __name__ == "__main__":
    unittest.main()

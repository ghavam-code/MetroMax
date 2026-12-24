"""The station-export checker must tell unused BRT stops from missing export rows."""
from __future__ import annotations

import unittest

import check_station_export as checker


class CheckStationExportTest(unittest.TestCase):
    def test_metro_and_routed_brt_are_exported(self):
        used = {5202, 5239}
        self.assertEqual("exported", checker.classify(52, used, {52, 5202, 5239}))
        self.assertEqual("exported", checker.classify(5202, used, {52, 5202, 5239}))

    def test_unused_brt_is_intentionally_excluded(self):
        used = {5239}
        self.assertEqual("intentionally_excluded", checker.classify(5240, used, {5239}))
        self.assertTrue(checker.should_export(5239, used))
        self.assertFalse(checker.should_export(5240, used))

    def test_missing_and_unexpected_fail(self):
        used = {5239}
        self.assertEqual("missing_from_export", checker.classify(5239, used, set()))
        self.assertEqual("unexpected_in_export", checker.classify(5240, used, {5240}))

    def test_shipped_seed_keeps_5240_out_of_the_app_db(self):
        stations = checker.seed_stations()
        used = checker.used_ids()
        exported = checker.exported_ids()
        self.assertIn(5240, stations)
        self.assertNotIn(5240, used)
        self.assertIn(5239, used)
        self.assertNotIn(5240, exported)
        self.assertIn(5239, exported)
        self.assertEqual(0, checker.main())


if __name__ == "__main__":
    unittest.main()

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

    def test_shipped_seed_exports_every_directional_brt_stop(self):
        # Old unused ids such as 5240 left the seed with the directional rebuild; every remaining BRT stop is on a route.
        stations = checker.seed_stations()
        used = checker.used_ids()
        exported = checker.exported_ids()
        brt = {sid for sid in stations if sid >= checker.BRT_MIN_ID}
        self.assertEqual(435, len(brt))
        self.assertTrue(brt <= used)
        self.assertTrue(brt <= exported)
        self.assertFalse(any(5001 <= sid < 100000 for sid in stations))
        self.assertEqual(0, checker.main())


if __name__ == "__main__":
    unittest.main()

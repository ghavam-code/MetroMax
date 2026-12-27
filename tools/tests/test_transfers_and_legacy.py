"""Seed/asset transfer tables stay twins; approval is not hardcoded to line 103."""
import csv
import unittest
from pathlib import Path

REPO = Path(__file__).resolve().parents[2]


class TransferTableTest(unittest.TestCase):
    def test_seed_and_asset_match(self):
        seed = (REPO / "data/seed/brt/transfers.csv").read_text(encoding="utf-8-sig")
        asset = (REPO / "android/app/src/main/assets/database/brt_transfers.csv").read_text(encoding="utf-8-sig")
        self.assertEqual(seed, asset)

    def test_approved_rows_are_mahallati_platforms(self):
        with (REPO / "data/seed/brt/transfers.csv").open(encoding="utf-8-sig", newline="") as fh:
            rows = list(csv.DictReader(fh))
        valid = [r for r in rows if r["valid"] == "1"]
        self.assertEqual({142}, {int(r["metro_id"]) for r in valid})
        self.assertEqual({105429, 105427}, {int(r["platform_id"]) for r in valid})
        self.assertTrue(all(float(r["walk_m"]) > 0 and int(r["walk_s"]) > 0 for r in valid))
        self.assertTrue(all(r["enter"] in "01" and r["exit"] in "01" for r in valid))

    def test_approval_matches_platform_and_line_id_not_route_number(self):
        try:
            from metro_tools.brt.transfers import approved_pair, line_id_of
        except ImportError:
            from tools.metro_tools.brt.transfers import approved_pair, line_id_of
        self.assertEqual("brt-3", line_id_of("103"))
        self.assertEqual("brt-3", line_id_of("brt-3"))
        mahallati = {"B": (105429,), "R": (105427,)}
        other = {"B": (105423,), "R": (105400,)}
        self.assertTrue(approved_pair(142, "103", mahallati))
        self.assertFalse(approved_pair(142, "103", other))
        self.assertFalse(approved_pair(143, "103", mahallati))


class LegacyMapTest(unittest.TestCase):
    def test_mapping_file_has_old_ids(self):
        path = REPO / "android/app/src/main/assets/database/brt_legacy_ids.csv"
        self.assertTrue(path.exists())
        with path.open(encoding="utf-8-sig", newline="") as fh:
            rows = list(csv.DictReader(fh))
        self.assertTrue(any(r["old_id"] == "5062" for r in rows))
        mah = next(r for r in rows if r["old_id"] == "5062")
        if mah["status"] == "logical":
            self.assertEqual("105427", mah["new_id"])
        else:
            self.assertEqual("", mah["new_id"])


if __name__ == "__main__":
    unittest.main()

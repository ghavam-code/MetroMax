"""Exercise both projections without modifying owner data or app assets."""
import csv
import json
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch

import brt_transfer_import as importer
import poi_guide_build as guide
import write_brt_platforms
from metro_tools.brt import approved, transfers


class ApprovedProjectionTest(unittest.TestCase):
    def test_conflict(self):
        with self.assertRaises(ValueError):
            list(approved.apply_groups([dict(station_id=101152, logical_id=1)]))

    def test_rebuild_twice(self):
        original = guide.existing_guide()
        for _ in range(2):
            with TemporaryDirectory() as temp:
                root = Path(temp)
                platforms = root / "brt_platforms.csv"
                write_brt_platforms.main(platforms)
                with platforms.open(newline="") as stream:
                    rows = list(csv.DictReader(stream))
                groups = {r["platform_id"]: int(r["logical_id"]) for r in rows}
                self.assertEqual((435,435,300), (len(rows),len(groups),len(set(groups.values()))))
                self.assertEqual(101130, groups["101152"])
                self.assertEqual(original["brtLogical"], groups)
                active = transfers.approved_rows()
                self.assertEqual(137, len(active))
                self.assertEqual(274, sum(int(r["enter"])+int(r["exit"]) for r in active))
                importer.write_csv(root / "transfers.csv", active)
                self.assertEqual(importer._rows(importer.APK), importer._rows(root / "transfers.csv"))
                target = root / "attractions.json"
                with patch.multiple(guide, GUIDE=target, ASSIGN_OUT=root / "assignment", QA=root):
                    target.write_bytes(json.dumps(original).encode())
                    guide.build(True)
                    self.assertTrue(original == guide.existing_guide(), "Guide regeneration differs")

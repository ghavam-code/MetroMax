"""Synthetic Excel decisions: empty is not approval; directions stay independent."""
import csv
import tempfile
import unittest
from pathlib import Path

from openpyxl import Workbook

ROOT = Path(__file__).resolve().parents[2]


class TransferImportTest(unittest.TestCase):
    def setUp(self):
        import sys
        sys.path.insert(0, str(ROOT / "tools"))
        import brt_transfer_import as imp
        self.imp = imp

    def _book(self, rows):
        book = Workbook()
        sheet = book.active
        sheet.title = "بررسی سکوها"
        sheet.append([
            "مترو", "ایستگاه BRT", "خط", "جهت", "به سمت", "متر مستقیم", "پیاده", "وضعیت فعلی",
            "نظر مترو به سکو", "نظر سکو به مترو", "زمان پیشنهادی (ثانیه)", "یادداشت",
            "شناسه مترو", "شناسه سکو",
        ])
        for row in rows:
            sheet.append(row)
        path = Path(tempfile.mkdtemp()) / "review.xlsx"
        book.save(path)
        return path

    def test_empty_opinion_is_not_approval(self):
        path = self._book([[
            "بسیج", "محلاتی", 103, "B", "پایانه", 115.09, "مسیر", "بررسی نشده",
            None, None, 92, None, 142, 105429,
        ]])
        items = self.imp.read_excel(path)
        self.assertEqual("skip", items[0]["exit"])
        self.assertEqual("skip", items[0]["enter"])
        with (ROOT / "data/seed/brt/transfers.csv").open(encoding="utf-8-sig", newline="") as fh:
            current = list(csv.DictReader(fh))
        proposed, log = self.imp.apply_items(current, [{
            **items[0], "line_id": "brt-3", "walk_s": 92,
        }])
        self.assertEqual(len(current), len(proposed))
        self.assertEqual([], log)

    def test_reject_one_direction_keeps_the_other(self):
        current = [{
            "metro_id": "142", "platform_id": "105429", "line_id": "brt-3", "direction": "B",
            "walk_m": "115.09", "walk_s": "92", "enter": "1", "exit": "1", "valid": "1", "note": "old",
        }]
        proposed, log = self.imp.apply_items(current, [{
            "metro_id": 142, "platform_id": 105429, "line_id": "brt-3", "direction": "B",
            "enter": "no", "exit": "skip", "walk_s": None, "note": "", "walk_m": 115.09,
        }])
        self.assertEqual("0", proposed[0]["enter"])
        self.assertEqual("1", proposed[0]["exit"])
        self.assertTrue(log)

    def test_explicit_approval_adds_one_row_once(self):
        item = {
            "metro_id": 101, "platform_id": 105407, "line_id": "brt-1", "direction": "B",
            "enter": "yes", "exit": "yes", "walk_s": 80, "note": "ok", "walk_m": 120.5,
        }
        first, _ = self.imp.apply_items([], [item])
        second, log = self.imp.apply_items(first, [item])
        self.assertEqual(1, len(first))
        self.assertEqual(first, second)
        self.assertEqual([], log)

    def test_unknown_ids_fail_closed(self):
        platforms, patterns, members, coords, cities = self.imp.load_network()
        with self.assertRaises(ValueError):
            self.imp.validate([{
                "metro_id": 1, "platform_id": 105429, "line": 103, "direction": "B",
                "exit": "yes", "enter": "yes", "walk_s": 10, "note": "", "walk_m": 10,
            }], platforms, patterns, {142}, members, coords, cities)

    def test_platform_must_belong_to_line_and_direction(self):
        platforms, patterns, members, coords, cities = self.imp.load_network()
        with self.assertRaises(ValueError) as raised:
            self.imp.validate([{
                "metro_id": 142, "platform_id": 102107, "line": "brt-1", "direction": "B",
                "exit": "yes", "enter": "yes", "walk_s": 80, "note": "", "walk_m": 10,
            }], platforms, patterns, {142}, members, coords, cities)
        self.assertIn("not on brt-1 B", str(raised.exception))
        metres = self.imp.distance_m(coords[142], coords[102107])
        self.imp.validate([{
            "metro_id": 142, "platform_id": 102107, "line": 110, "direction": "B",
            "exit": "skip", "enter": "skip", "walk_s": 80, "note": "", "walk_m": metres,
        }], platforms, patterns, {142}, members, coords, cities)

    def test_excel_distance_must_match_coordinates(self):
        platforms, patterns, members, coords, cities = self.imp.load_network()
        with self.assertRaises(ValueError) as raised:
            self.imp.validate([{
                "metro_id": 142, "platform_id": 105429, "line": 103, "direction": "B",
                "exit": "skip", "enter": "skip", "walk_s": 92, "note": "", "walk_m": 10,
            }], platforms, patterns, {142}, members, coords, cities)
        self.assertIn("Walk mismatch", str(raised.exception))

    def test_owner_workbook_dry_run_changes_nothing(self):
        result = self.imp.run(self.imp.DEFAULT_XLSX, apply=False)
        self.assertEqual(137, result["excel_rows"])
        self.assertEqual(2, result["current"])
        self.assertEqual(2, result["proposed"])
        self.assertEqual([], result["changes"])
        self.assertFalse(result["applied"])


if __name__ == "__main__":
    unittest.main()

"""Synthetic Excel decisions: empty is not approval; directions stay independent."""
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
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        path = Path(folder.name) / "review.xlsx"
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
        current = []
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

    def test_apk_directions_and_membership(self):
        platforms, patterns, members, _, _ = self.imp.apk_network()
        routes = {r["route_id"] for r in patterns.values()}
        self.assertEqual(20, len(routes))
        self.assertEqual(435, len(platforms))
        self.assertEqual(300, len({r["logical_id"] for r in platforms.values()}))
        for sid in (101152, 101130):
            self.assertEqual("101130", platforms[sid]["logical_id"])
        self.assertEqual(438, len(members))
        self.assertEqual(set(platforms), {sid for sid, _, _ in members})

    def test_note_only_change_is_reported_once(self):
        item = dict(metro_id=142, platform_id=105429, line_id="brt-3", direction="B",
                    enter="yes", exit="skip", walk_s=92, note="initial", walk_m=115.09)
        current, _ = self.imp.apply_items([], [item])
        item["note"] = "reviewed"
        updated, log = self.imp.apply_items(current, [item])
        self.assertEqual(len(log), 1)
        self.assertEqual(updated[0]["note"], "reviewed")
        self.assertEqual((updated, []), self.imp.apply_items(updated, [item]))

    def test_estimate_matches_planner(self):
        planner = (ROOT / "android/app/src/main/java/ir/metromax/planner/TripPlanner.kt").read_text(encoding="utf8")
        self.assertIn(f"val walkMps: Double = {self.imp.WALK_MPS}", planner)
        self.assertEqual(92, self.imp.estimate_seconds(115.09))
        self.assertEqual(99, self.imp.estimate_seconds(124.99))
        for value in (0, -1, float("nan"), float("inf")):
            with self.assertRaises(ValueError):
                self.imp.estimate_seconds(value)

    def test_unknown_ids_fail_closed(self):
        platforms, patterns, members, coords, cities = self.imp.apk_network()
        with self.assertRaises(ValueError):
            self.imp.validate([{
                "metro_id": 1, "platform_id": 105429, "line": 103, "direction": "B",
                "exit": "yes", "enter": "yes", "walk_s": 10, "note": "", "walk_m": 10,
            }], platforms, patterns, {142}, members, coords, cities)

    def test_platform_must_belong_to_line_and_direction(self):
        platforms, patterns, members, coords, cities = self.imp.apk_network()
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
        platforms, patterns, members, coords, cities = self.imp.apk_network()
        with self.assertRaises(ValueError) as raised:
            self.imp.validate([{
                "metro_id": 142, "platform_id": 105429, "line": 103, "direction": "B",
                "exit": "skip", "enter": "skip", "walk_s": 92, "note": "", "walk_m": 10,
            }], platforms, patterns, {142}, members, coords, cities)
        self.assertIn("Walk mismatch", str(raised.exception))

    def test_pair_rolls_back_if_apk_switch_fails(self):
        from unittest.mock import patch
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            seed, apk = root / "seed", root / "apk"
            for path in (seed, apk):
                path.write_bytes(b"original")
            original = Path.replace

            def switch(path, target):
                if target == apk:
                    raise PermissionError("locked")
                return original(path, target)

            with patch.multiple(self.imp, SEED=seed, APK=apk, QA=root), patch.object(Path, "replace", switch):
                folder = self.imp.backup_current()
                with self.assertRaises(PermissionError):
                    self.imp.replace_pair([], folder)
            self.assertEqual(seed.read_bytes(), b"original")
            self.assertEqual(apk.read_bytes(), b"original")

    def test_blank_workbook_preserves_current(self):
        from unittest.mock import patch
        path = self._book([[
            "metro", "platform", 103, "B", "", 115.09, "", "",
            None, None, 92, None, 142, 105429,
        ]])
        current = [dict(metro_id="142", platform_id="105429", line_id="brt-3", direction="B")]
        network = (
            {105429: {"logical_id": 105429}},
            {("brt-3", "B"): {"number": 103, "line_id": "brt-3"}},
            {(105429, "brt-3", "B")},
            {142: object(), 105429: object()},
            {142: "متروی تهران", 105429: "تندروی تهران"},
        )
        with patch.object(self.imp, "load_network", return_value=network), \
                patch.object(self.imp, "metro_station_ids", return_value={142}), \
                patch.object(self.imp, "distance_m", return_value=115.09), \
                patch.object(self.imp, "_rows", return_value=current):
            result = self.imp.run(path, apply=False)
        self.assertEqual(len(current), result["proposed"])
        self.assertEqual([], result["changes"])
        self.assertFalse(result["applied"])


if __name__ == "__main__":
    unittest.main()

import unittest
from pathlib import Path
import sys

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import unlock_phone as unlock


class UnlockPhoneTests(unittest.TestCase):
    def test_owner_pattern_is_the_top_and_right_edge(self):
        self.assertEqual(unlock.parse_pattern("1-2-3-6-9"), [1, 2, 3, 6, 9])

    def test_rejects_a_skipped_middle_cell(self):
        with self.assertRaises(ValueError):
            unlock.parse_pattern("1-3-9")

    def test_centres_follow_the_pattern_view(self):
        bounds = (56, 780, 664, 1388)
        self.assertEqual(unlock.cell_center(bounds, 1), (157, 881))
        self.assertEqual(unlock.cell_center(bounds, 3), (562, 881))
        self.assertEqual(unlock.cell_center(bounds, 9), (562, 1286))

    def test_finds_lock_pattern_view_bounds(self):
        dump = (
            '<node resource-id="com.android.systemui:id/lockPatternView" '
            'class="android.view.View" bounds="[56,780][664,1388]" />'
        )
        self.assertEqual(unlock.pattern_bounds(dump), (56, 780, 664, 1388))

    def test_gesture_stays_inside_the_view(self):
        bounds = (56, 780, 664, 1388)
        points = unlock.gesture_points(bounds, [1, 2, 3, 6, 9])
        self.assertGreater(len(points), 5)
        self.assertEqual(points[0], unlock.cell_center(bounds, 1))
        self.assertEqual(points[-1], unlock.cell_center(bounds, 9))
        for x, y in points:
            self.assertTrue(56 <= x <= 664 and 780 <= y <= 1388)

    def test_drawing_order_follows_the_owner_path(self):
        bounds = (56, 780, 664, 1388)
        points = unlock.gesture_points(bounds, unlock.parse_pattern("1-2-3-6-9"))
        start, top_right, end = points[0], unlock.cell_center(bounds, 3), points[-1]
        self.assertLess(start[0], top_right[0])
        self.assertEqual(start[1], top_right[1])
        self.assertEqual(top_right[0], end[0])
        self.assertLess(top_right[1], end[1])
        self.assertIn(top_right, points)



if __name__ == "__main__":
    unittest.main()

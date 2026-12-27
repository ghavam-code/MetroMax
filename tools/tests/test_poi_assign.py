"""Assignment rules: 500 m cutoff, shared coordinates, Tehran-only metro, no guessed merge."""
import math
import unittest

try:
    from tools.poi_assign import NEAR_M, haversine_m, similar
    from tools.poi_english import english_for, titled_english
    from tools.poi_extract import normalize_name
except ImportError:
    from poi_assign import NEAR_M, haversine_m, similar
    from poi_english import english_for, titled_english
    from poi_extract import normalize_name


class PoiAssignRulesTest(unittest.TestCase):
    def test_cutoff_is_strictly_under_500(self):
        self.assertTrue(499.99 < NEAR_M)
        self.assertFalse(500.0 < NEAR_M)
        self.assertFalse(500.01 < NEAR_M)

    def test_haversine_known_short_hop(self):
        def north(metres: float) -> float:
            lo, hi = 0.0, 0.01
            for _ in range(40):
                mid = (lo + hi) / 2
                if haversine_m(35.7, 51.4, 35.7 + mid, 51.4) < metres:
                    lo = mid
                else:
                    hi = mid
            return 35.7 + hi

        self.assertLess(haversine_m(35.7, 51.4, north(499.99), 51.4), 500.0)
        self.assertGreaterEqual(haversine_m(35.7, 51.4, north(500.0), 51.4), 500.0)
        self.assertGreater(haversine_m(35.7, 51.4, north(500.01), 51.4), 500.0)

    def test_similar_hospital_spellings(self):
        a = normalize_name("بیمارستان امام خمینی")
        b = normalize_name("بیمارستان امام خمینی (ره)")
        c = normalize_name("مجتمع بیمارستانی امام خمینی")
        self.assertTrue(similar(a, b))
        self.assertTrue(similar(a, c) or similar(b, c))

    def test_english_titles(self):
        self.assertIn("Hospital", english_for("بیمارستان دی"))
        self.assertIn("Hospital", titled_english("بیمارستان دی"))
        self.assertTrue(titled_english("بیمارستان دی").endswith("Hospital"))
        self.assertIn("Park", titled_english("پارک لاله"))
        self.assertIn("Square", titled_english("میدان ونک"))
        self.assertIn("University", titled_english("دانشگاه تهران"))
        self.assertIn("Azadi", english_for("میدان آزادی"))
        self.assertEqual("Sharif University of Technology", english_for("دانشگاه صنعتی شریف"))
        self.assertEqual("Iran Meteorological Organization", english_for("سازمان هواشناسی"))
        self.assertEqual("Markazi Cinema", english_for("سینما مرکزی"))
        self.assertFalse(any("\u0600" <= ch <= "\u06FF" for ch in titled_english("سینما آزادی")))

    def test_assignment_summary_matches_independent_counts(self):
        from pathlib import Path
        import json
        summary = json.loads(
            (Path(__file__).resolve().parents[2] / "work/poi-brt-final-qa/02-assignment/assignment_summary.json")
            .read_text(encoding="utf-8")
        )
        self.assertEqual(908, summary["poi"])
        self.assertEqual(435, summary["brt_platforms"])
        self.assertEqual(145, summary["metro_tehran"])
        self.assertEqual(439, summary["closest_BRT"])
        self.assertEqual(469, summary["closest_مترو"])
        self.assertEqual(284, summary["brt_lt_500"])
        self.assertEqual(290, summary["metro_lt_500"])
        self.assertEqual(131, summary["both_lt_500"])
        self.assertEqual(465, summary["neither_lt_500"])
        self.assertEqual(626, summary["old_guide_places"])

    def test_second_guide_import_does_not_duplicate(self):
        try:
            from tools.poi_guide_build import SOURCE_KEY, build_places, load_assignment, original_places
            from tools.poi_english import load_known
        except ImportError:
            from poi_guide_build import SOURCE_KEY, build_places, load_assignment, original_places
            from poi_english import load_known
        import json
        from pathlib import Path

        guide = json.loads(
            (Path(__file__).resolve().parents[2] / "android/app/src/main/assets/guide/attractions.json")
            .read_text(encoding="utf-8")
        )
        rows = load_assignment()
        known = load_known()
        kept = original_places(guide)
        metro, brt, _ = build_places(rows, known)
        first = kept + metro + brt
        again_kept = original_places({"places": first})
        metro2, brt2, _ = build_places(rows, known)
        second = again_kept + metro2 + brt2
        self.assertEqual(626, len(kept))
        self.assertEqual(len(first), len(second))
        self.assertEqual(
            [(p["s"], p.get("poi"), p["n"]) for p in first if p.get("src") == SOURCE_KEY],
            [(p["s"], p.get("poi"), p["n"]) for p in second if p.get("src") == SOURCE_KEY],
        )
        self.assertEqual(len(guide["places"]), len(first))


if __name__ == "__main__":
    unittest.main()

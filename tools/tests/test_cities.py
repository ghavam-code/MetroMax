"""The city registry has two copies: tools/metro_tools/cities.py and the app's model/City.kt. They must agree on each
city's plane origin, box and map files, or the street map would be drawn shifted under the metro."""

import re
import unittest
from pathlib import Path

from metro_tools import cities

CITY_KT = Path(__file__).resolve().parents[2] / "android/app/src/main/java/ir/metromax/model/City.kt"


class CitiesAgreeTest(unittest.TestCase):
    def test_app_and_tools_have_the_same_cities(self):
        kt = CITY_KT.read_text(encoding="utf-8")
        found = {}
        for m in re.finditer(r'\b[A-Z]+\(\s*"(\w+)".*?CityMap\(([^)]*)\)', kt, re.S):
            args = [a.strip() for a in m.group(2).split(",")]
            found[m.group(1)] = (tuple(float(a) for a in args[:6]), args[6].strip('"'), args[7].strip('"'))
        self.assertEqual(set(found), set(cities.BY_SLUG))
        for slug, (nums, roads, borders) in found.items():
            c = cities.BY_SLUG[slug]
            s, w, n, e = c.bbox
            self.assertEqual(nums, (c.lat0, c.lon0, s, w, n, e), slug)
            self.assertEqual((roads, borders), (c.roads_asset, c.borders_asset), slug)

    def test_the_origin_is_inside_the_box(self):
        for c in cities.ALL:
            s, w, n, e = c.bbox
            self.assertTrue(s < c.lat0 < n and w < c.lon0 < e, c.slug)


if __name__ == "__main__":
    unittest.main()

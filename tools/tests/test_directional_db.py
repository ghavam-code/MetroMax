"""Cross-check the exported reference against independent stop and shape sequences."""
import sqlite3
import unittest
from metro_tools import paths, seed
from metro_tools.brt.directional import read, project
from metro_tools.brt.platforms import CORRIDORS


class DirectionalExportTest(unittest.TestCase):
    def test_all_hops_and_coordinates(self):
        _, points, routes, groups, shapes, _ = read()
        folder = paths.SEED / "brt"
        ids = {x["source_station_code"]:int(x["station_id"]) for x in seed.read_csv(folder/"source_map.csv")}
        self.assertEqual(len(set(ids.values())), 435)
        db = sqlite3.connect(paths.APP_DB.as_uri()+"?mode=ro", uri=True)
        self.addCleanup(db.close)
        seen = set()
        for line, b, r in CORRIDORS:
            sequences = []
            for direction, key in (("B",b),("R",r)):
                self.assertEqual(routes[key][2], direction)
                codes = [str(row[6]) for row in groups[key]]
                pattern = [ids[c] for c in codes]
                sequences.append(pattern)
                actual = db.execute("select station_id,lon,lat from route_stop join station on station.id=station_id where route_id=? order by seq",(line+":"+direction,)).fetchall()
                self.assertEqual(actual, [(ids[c], *points[c]) for c in codes])
                indexes = [project(points[c],shapes[key])[1] for c in codes]
                for i,(a,z) in enumerate(zip(pattern,pattern[1:])):
                    hop = line,min(a,z),max(a,z)
                    self.assertNotIn(hop, seen)
                    seen.add(hop)
                    via = db.execute("select lon,lat from geo_track where line_id=? and station_a=? and station_b=? order by seq",hop).fetchall()
                    if a > z:
                        via.reverse()
                    self.assertEqual(via, list(map(tuple,shapes[key][indexes[i]+1:indexes[i+1]+1])))
            self.assertNotEqual(sequences[0], sequences[1][::-1])
        self.assertEqual(len(seen),418)

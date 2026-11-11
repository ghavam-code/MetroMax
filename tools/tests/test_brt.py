"""Tehran BRT: OSM parsing, seed ids, map layout and GPS labels (synthetic data)."""

import json
import tempfile
import unittest
from pathlib import Path

from metro_tools import brt, db, labeling, seed
from metro_tools.config import LABELING


def node(nid, name, lat, lon):
    return {"type": "node", "id": nid, "lat": lat, "lon": lon, "tags": {"name": name}}


class BrtTest(unittest.TestCase):
    def setUp(self):
        self.tmp = Path(tempfile.mkdtemp())

    def raw(self, elements) -> Path:
        p = self.tmp / "brt.json"
        p.write_text(json.dumps({"elements": elements}, ensure_ascii=False), encoding="utf-8")
        return p

    def test_clean_name(self):
        self.assertEqual(brt.clean_name("باغ فردوس، جنوب به شمال - سامانه ۷ تندرو"), ("باغ فردوس", 7))
        self.assertEqual(brt.clean_name("امام حسین - سامانه ۱ تندرو"), ("امام حسین", 1))
        self.assertEqual(brt.clean_name("ایستگاه تندرو پسیان"), ("پسیان", None))

    def test_relation_order_and_platform_merge(self):
        # Line 7 (ref 107): A -> B -> C; B's two platforms are one station; D only as a loose node.
        elements = [
            node(1, "الف - سامانه ۷ تندرو", 35.700, 51.400),
            node(2, "ب، جنوب به شمال - سامانه ۷ تندرو", 35.7045, 51.4001),
            node(3, "ب، شمال به جنوب - سامانه ۷ تندرو", 35.7046, 51.3999),
            node(4, "ج - سامانه ۷ تندرو", 35.709, 51.400),
            node(5, "د - سامانه ۷ تندرو", 35.7135, 51.400),
            {"type": "relation", "id": 9, "tags": {"ref": "107", "network": "BRT"},
             "members": [{"type": "node", "ref": i, "role": "platform"} for i in (1, 2, 3, 4)]},
        ]
        lines = brt.parse(self.raw(elements))
        self.assertEqual(len(lines), 1)
        self.assertEqual(lines[0].number, 7)
        self.assertEqual([s.name_fa for s in lines[0].stops], ["الف", "ب", "ج", "د"])
        self.assertEqual(lines[0].stops[1].osm_ids, {2, 3})

    def test_loose_nodes_ordered_along_the_street(self):
        elements = [node(i, f"{n} - سامانه ۴ تندرو", 35.70, lon)
                    for i, (n, lon) in enumerate([("ج", 51.42), ("الف", 51.40), ("ب", 51.41)], start=1)]
        stops = brt.parse(self.raw(elements))[0].stops
        names = [s.name_fa for s in stops]
        self.assertIn(names, (["الف", "ب", "ج"], ["ج", "ب", "الف"]))

    def test_seed_keeps_ids_and_writes_both_directions(self):
        elements = [node(1, "الف - سامانه ۱ تندرو", 35.70, 51.40), node(2, "ب - سامانه ۱ تندرو", 35.70, 51.41)]
        seed_dir = self.tmp / "seed" / "brt"
        counts = brt.write_seed(brt.parse(self.raw(elements)), seed_dir)
        self.assertEqual(counts, {"lines": 1, "stations": 2, "routes": 2, "route_stops": 4})
        first = seed.read_csv(seed_dir / "stations.csv")
        self.assertEqual([r["id"] for r in first], [str(brt.FIRST_STATION_ID), str(brt.FIRST_STATION_ID + 1)])
        # A third station appears in OSM: the old ids stay.
        elements.append(node(3, "ج - سامانه ۱ تندرو", 35.70, 51.42))
        brt.write_seed(brt.parse(self.raw(elements)), seed_dir)
        again = {r["name_fa"]: r["id"] for r in seed.read_csv(seed_dir / "stations.csv")}
        self.assertEqual(again["الف"], str(brt.FIRST_STATION_ID))
        self.assertEqual(again["ج"], str(brt.FIRST_STATION_ID + 2))
        line = seed.read_csv(seed_dir / "lines.csv")[0]
        self.assertEqual(line["network"], brt.NETWORK)

    def test_guide_orders_and_osm_places(self):
        osm_lines = [brt.BrtLine(7, [brt.Stop("الف", 35.70, 51.40, {1}), brt.Stop("امام حسین", 35.71, 51.40, {2}),
                                     brt.Stop("ج", 35.72, 51.40, {3})])]
        guide = [{"line": "7", "seq": str(i), "name_fa": n} for i, n in enumerate(["الف", "ب", "میدان امام حسین (ع)"])]
        line = brt.apply_guide(osm_lines, guide)[0]
        # Guide order and names; "ب" has no position yet; "ج" (OSM only) is kept, placed by position.
        self.assertEqual([s.name_fa for s in line.stops], ["الف", "ب", "میدان امام حسین (ع)", "ج"])
        self.assertEqual([s.located for s in line.stops], [True, False, True, True])
        self.assertEqual(line.stops[2].osm_ids, {2})
        self.assertNotEqual(brt.name_key("انقلاب شمالی"), brt.name_key("انقلاب جنوبی"))

    def test_unplaced_stations_follow_their_neighbours_on_the_map(self):
        conn = db.connect(self.tmp / "f.db")
        conn.execute("INSERT INTO line (id, ref, network, name_fa, name_en, color) VALUES ('brt-7', 'BRT7', ?, 't', 't', '#000000')", (brt.NETWORK,))
        conn.execute("INSERT INTO route VALUES ('brt-7:a', 'brt-7', NULL, '', '')")
        base = brt.FIRST_STATION_ID
        for i, (x, y) in enumerate([(0, 0), (None, None), (2, 0), (None, None)]):
            conn.execute("INSERT INTO station (id, name_fa, name_en, map_x, map_y) VALUES (?, ?, '', ?, ?)", (base + i, str(i), x, y))
            conn.execute("INSERT INTO route_stop (route_id, seq, station_id) VALUES ('brt-7:a', ?, ?)", (i, base + i))
        self.assertEqual(brt._fill_along_routes(conn, set()), 1)
        got = {r[0]: (r[1], r[2]) for r in conn.execute("SELECT id, map_x, map_y FROM station")}
        self.assertEqual(got[base + 1], (1.0, 0.0))     # between its neighbours
        self.assertEqual(got[base + 3], (None, None))   # beyond the last placed one: not guessed

    def test_layout_puts_brt_by_the_metro(self):
        conn = db.connect(self.tmp / "m.db")
        # Metro stations on a regular grid: map = 1 hop per km, y down.
        for i, (lat, lon) in enumerate([(35.70, 51.40), (35.70, 51.41), (35.709, 51.40), (35.709, 51.41)], start=1):
            x, y = brt._xy(lat, lon)
            conn.execute("INSERT INTO station (id, name_fa, name_en, lat, lon, map_x, map_y) VALUES (?, ?, '', ?, ?, ?, ?)",
                         (i, f"m{i}", lat, lon, x / 1000, -y / 1000))
        conn.execute("INSERT INTO station (id, name_fa, name_en, lat, lon) VALUES (?, 'b', '', 35.70, 51.40)",
                     (brt.FIRST_STATION_ID,))
        conn.commit()
        self.assertEqual(brt.layout(conn), 1)
        r = conn.execute("SELECT map_x, map_y FROM station WHERE id = ?", (brt.FIRST_STATION_ID,)).fetchone()
        m = conn.execute("SELECT map_x, map_y FROM station WHERE id = 1").fetchone()
        self.assertAlmostEqual(r[0], m[0], places=2)
        self.assertAlmostEqual(r[1], m[1], places=2)

    def test_gps_labels_need_a_precise_standing_fix(self):
        conn = db.connect(self.tmp / "g.db")
        conn.execute("INSERT INTO station (id, name_fa, name_en, lat, lon) VALUES (?, 'b', '', 35.70, 51.40)",
                     (brt.FIRST_STATION_ID,))
        conn.execute("INSERT INTO device (hash, first_seen) VALUES ('d', 0)")
        conn.execute("INSERT INTO import_batch (id, file_name, sha256, imported_at, device_hash, format) VALUES (1, 'f', 'h', 0, 'd', 'x')")
        conn.execute("INSERT INTO session (id, device_hash, batch_id, mode, started_at) VALUES ('s', 'd', 1, 'trip', 0)")
        rows = [  # (t, lat, lon, acc, speed)
            (1, 35.70005, 51.40, 8, 0.2),    # at the platform: labelled
            (2, 35.70005, 51.40, 30, 0.2),   # rough fix
            (3, 35.70005, 51.40, 8, 9.0),    # driving past
            (4, 35.7010, 51.40, 8, 0.0),     # 110 m away (traffic light)
        ]
        for t, lat, lon, acc, speed in rows:
            conn.execute("INSERT INTO scan (session_id, t, motion, gps_lat, gps_lon, gps_acc, gps_speed) "
                         "VALUES ('s', ?, 'STILL', ?, ?, ?, ?)", (t, lat, lon, acc, speed))
        conn.commit()
        got = labeling.gps_labels(conn, LABELING)
        t_of = {r[0]: r[1] for r in conn.execute("SELECT id, t FROM scan")}
        self.assertEqual({t_of[k]: v for k, v in got.items()}, {1: brt.FIRST_STATION_ID})


    def test_marked_station_gets_its_position_from_the_fix(self):
        seed_dir = self.tmp / "seed" / "brt"
        seed.write_csv(seed_dir / "stations.csv", seed.STATION_FIELDS,
                       [{"id": str(brt.FIRST_STATION_ID), "name_fa": "ب", "name_en": "", "lat": "", "lon": "", "underground": "0", "osm_ids": ""}])
        conn = db.connect(self.tmp / "p.db")
        conn.execute("INSERT INTO station (id, name_fa, name_en) VALUES (?, 'ب', '')", (brt.FIRST_STATION_ID,))
        conn.execute("INSERT INTO device (hash, first_seen) VALUES ('d', 0)")
        conn.execute("INSERT INTO import_batch (id, file_name, sha256, imported_at, device_hash, format) VALUES (1, 'f', 'h', 0, 'd', 'x')")
        conn.execute("INSERT INTO session (id, device_hash, batch_id, mode, started_at) VALUES ('s', 'd', 1, 'survey', 0)")
        conn.execute("INSERT INTO mark (session_id, t, station_id, kind) VALUES ('s', 50000, ?, 'arrived')", (brt.FIRST_STATION_ID,))
        for t, lat, acc in [(45000, 35.7001, 8), (52000, 35.7003, 10), (53000, 35.8, 60), (90000, 35.9, 5)]:
            conn.execute("INSERT INTO scan (session_id, t, motion, gps_lat, gps_lon, gps_acc) VALUES ('s', ?, 'STILL', ?, 51.4, ?)",
                         (t, lat, acc))
        conn.commit()
        self.assertEqual(brt.place_from_marks(conn, seed_dir), 1)
        row = seed.read_csv(seed_dir / "stations.csv")[0]
        self.assertAlmostEqual(float(row["lat"]), 35.7002, places=5)      # the two precise fixes near the mark
        self.assertEqual(brt.place_from_marks(conn, seed_dir), 0)          # placed once



    def test_line_times_spread_the_trip_over_its_hops(self):
        routes = [{"id": "brt-7:a", "line_id": "brt-7"}]
        stops = [{"route_id": "brt-7:a", "seq": str(i), "station_id": str(5001 + i)} for i in range(11)]
        rows = [{"line_id": "brt-7", "end_to_end_min": "20", "headway_day_min": "1.5", "headway_night_min": "20",
                 "first": "06:00", "last": "22:30"}]
        self.assertEqual(seed._line_times(rows, stops, routes), [("brt-7", 120, 90, 1200, 21600, 81000)])


if __name__ == "__main__":
    unittest.main()

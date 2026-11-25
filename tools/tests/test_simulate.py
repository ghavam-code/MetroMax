import json
import random
import sqlite3
import tempfile
import unittest
from pathlib import Path

from metro_tools import simulate
from metro_tools.simulate import CellChoice, Stop

KNOWLEDGE = {
    1: [CellChoice("432", "11", "LTE", 111, 1.0, 10, 1800, -90)],
    2: [CellChoice("432", "11", "LTE", 222, 1.0, 20, 1800, -88)],
    3: [CellChoice("432", "11", "LTE", 333, 1.0, 30, 1800, -92)],
}


class StopsAndPosition(unittest.TestCase):
    def test_the_train_stands_in_the_middle_stations_but_not_at_the_ends(self):
        stops = simulate.stops_of([(1, 0), (2, 120), (3, 240)], dwell_s=30)
        self.assertEqual((stops[0].arrive_s, stops[0].depart_s), (0, 0))
        self.assertEqual((stops[1].arrive_s, stops[1].depart_s), (120, 150))
        self.assertEqual((stops[2].arrive_s, stops[2].depart_s), (240, 240))

    def test_a_stop_never_outlasts_the_gap_to_the_next_arrival(self):
        stops = simulate.stops_of([(1, 0), (2, 20), (3, 25)], dwell_s=30)
        self.assertLess(stops[1].depart_s, stops[2].arrive_s)

    def test_position_between_stations_goes_from_zero_to_one(self):
        stops = simulate.stops_of([(1, 0), (2, 120), (3, 240)])
        here, ahead, f = simulate.position_at(stops, 60)
        self.assertEqual((here, ahead), (1, 2))
        self.assertAlmostEqual(f, 0.5, delta=0.05)
        self.assertEqual(simulate.position_at(stops, 130), (2, None, 0.0))      # standing in station 2
        self.assertEqual(simulate.position_at(stops, 10_000), (3, None, 0.0))   # past the end


class Cells(unittest.TestCase):
    def test_a_clean_ride_hears_the_serving_cell_of_the_nearer_station(self):
        rng = random.Random(1)
        cells = simulate.heard_cells(1, 2, 0.1, KNOWLEDGE, rng)
        self.assertEqual(cells[0]["cid"], 111)
        self.assertTrue(cells[0]["reg"])
        late = simulate.heard_cells(1, 2, 0.9, KNOWLEDGE, random.Random(1))
        self.assertEqual(late[0]["cid"], 222)

    def test_a_station_the_database_does_not_know_gives_an_unknown_cell(self):
        cells = simulate.heard_cells(99, None, 0.0, KNOWLEDGE, random.Random(1))
        self.assertGreaterEqual(cells[0]["cid"], simulate.UNKNOWN_CID_BASE)

    def test_an_unmapped_station_keeps_the_same_unknown_cell_on_every_scan(self):
        a = simulate.heard_cells(1, None, 0.0, KNOWLEDGE, random.Random(1), unmapped=frozenset({1}))
        b = simulate.heard_cells(1, None, 0.0, KNOWLEDGE, random.Random(2), unmapped=frozenset({1}))
        self.assertEqual(a[0]["cid"], b[0]["cid"])
        self.assertGreaterEqual(a[0]["cid"], simulate.UNKNOWN_CID_BASE)


class Rides(unittest.TestCase):
    def setUp(self):
        self.stops = simulate.stops_of([(1, 0), (2, 120), (3, 240)])

    def test_the_same_seed_gives_the_same_ride(self):
        a = simulate.build_ride(self.stops, KNOWLEDGE, "tehran-1", 0, seed=5, noise=0.3)
        b = simulate.build_ride(self.stops, KNOWLEDGE, "tehran-1", 0, seed=5, noise=0.3)
        self.assertEqual(a, b)

    def test_scans_are_three_seconds_apart_and_marks_hold_the_truth(self):
        ride = simulate.build_ride(self.stops, KNOWLEDGE, "tehran-1", 1_000_000, seed=1, noise=0.0)
        times = [s["t"] for s in ride["scans"]]
        self.assertTrue(all(b - a == 3_000 for a, b in zip(times, times[1:])))
        self.assertEqual([m["station_id"] for m in ride["marks"]], [1, 2, 3])
        self.assertEqual(ride["marks"][1]["t"], 1_000_000 + 120_000)

    def test_noise_drops_some_scans(self):
        clean = simulate.build_ride(self.stops, KNOWLEDGE, "tehran-1", 0, seed=1, noise=0.0)
        noisy = simulate.build_ride(self.stops, KNOWLEDGE, "tehran-1", 0, seed=1, noise=1.0)
        self.assertLess(len(noisy["scans"]), len(clean["scans"]))

    def test_the_export_document_has_the_fields_the_app_reads(self):
        doc = simulate.export_doc([simulate.build_ride(self.stops, KNOWLEDGE, "tehran-1", 0)], 5)
        self.assertEqual(sorted(doc), ["app_version", "device", "exported_at", "format", "reference_data_version", "sessions"])
        scan = doc["sessions"][0]["scans"][0]
        self.assertEqual(sorted(scan), ["cells", "motion", "t"])
        self.assertEqual(sorted(scan["cells"][0]), ["arfcn", "cid", "mcc", "mnc", "pci", "rat", "reg", "rsrp", "rsrq", "slot"])
        json.dumps(doc)                                                      # serialisable


class FromDatabase(unittest.TestCase):
    def test_the_longest_pattern_and_the_verified_cells_are_read(self):
        conn = sqlite3.connect(":memory:")
        conn.executescript("""
            CREATE TABLE route (id TEXT, line_id TEXT);
            CREATE TABLE tt_pattern (id INTEGER, route_id TEXT);
            CREATE TABLE tt_pattern_stop (pattern_id INTEGER, seq INTEGER, station_id INTEGER, offset_s INTEGER);
            CREATE TABLE tt_trip (pattern_id INTEGER, trip_no INTEGER, start_s INTEGER);
            CREATE TABLE cell_station (mcc TEXT, mnc TEXT, rat TEXT, cid INTEGER, station_id INTEGER, status TEXT, weight REAL,
                                       pci INTEGER, arfcn INTEGER, rsrp_avg REAL);
            INSERT INTO route VALUES ('r1', 'tehran-1');
            INSERT INTO tt_pattern VALUES (1, 'r1'), (2, 'r1');
            INSERT INTO tt_pattern_stop VALUES (1,1,10,0),(1,2,11,60),(2,1,10,0),(2,2,11,60),(2,3,12,120);
            INSERT INTO tt_trip VALUES (2, 1, 30000), (2, 2, 28800);
            INSERT INTO cell_station VALUES ('432','11','LTE',5,10,'verified',3.0,1,1800,-90), ('432','11','LTE',6,10,'rejected',9.0,1,1800,-90);
        """)
        pid, line, offsets, first = simulate.load_pattern(conn, None)
        self.assertEqual((pid, line, len(offsets), first), (2, "tehran-1", 3, 28800))
        known = simulate.load_knowledge(conn)
        self.assertEqual([c.cid for c in known[10]], [5])                    # the rejected cell is not used


if __name__ == "__main__":
    unittest.main()

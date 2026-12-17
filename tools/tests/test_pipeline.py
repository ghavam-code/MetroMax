"""End-to-end tests of import -> label -> promote -> export on a synthetic line.

Line "t-1":  A(1) - B(2) - C(3) - D(4) - E(5) - F(6)   (both directions)
"""

import gzip
import json
import sqlite3
import tempfile
import unittest
from pathlib import Path

from metro_tools import app_export, db, intake, labeling, promote

T0 = 1_780_000_000_000         # a fixed day
DAY = 86_400_000
S = 1000


def make_db(tmp: Path) -> sqlite3.Connection:
    conn = db.connect(tmp / "master.db")
    conn.execute("INSERT INTO line (id, ref, network, name_fa, name_en, color) VALUES ('t-1', '1', 'test', 'خط ۱', 'Line 1', '#FF0000')")
    for i, name in enumerate("ABCDEF", start=1):
        conn.execute("INSERT INTO station (id, name_fa, name_en) VALUES (?, ?, ?)", (i, name, name))
    conn.execute("INSERT INTO route VALUES ('t-1:a', 't-1', 1, 'به سمت F', 'towards F')")
    conn.execute("INSERT INTO route VALUES ('t-1:b', 't-1', 2, 'به سمت A', 'towards A')")
    for seq, st in enumerate(range(1, 7)):
        conn.execute("INSERT INTO route_stop (route_id, seq, station_id) VALUES ('t-1:a', ?, ?)", (seq, st))
        conn.execute("INSERT INTO route_stop (route_id, seq, station_id) VALUES ('t-1:b', ?, ?)", (seq, 7 - st))
    conn.commit()
    return conn


def cell(cid, pci=None, reg=True, mnc="11"):
    return {"slot": 0, "mcc": "432", "mnc": mnc, "rat": "LTE", "reg": reg, "area": 100,
            "cid": cid if reg else None, "pci": pci if pci is not None else cid % 500, "arfcn": 1850, "rsrp": -90}


def ride(start: int, stops: list[tuple[int, list[dict]]], hop_s: int = 90, stop_s: int = 30, step_s: int = 3):
    """Scans for a train ride: STILL at each stop (with the given cells), MOVING in between."""
    scans, t = [], start
    for i, (_, cells) in enumerate(stops):
        for k in range(0, stop_s + 1, step_s):
            scans.append({"t": t + k * S, "motion": "STILL", "cells": cells})
        t += stop_s * S
        if i < len(stops) - 1:
            for k in range(step_s, hop_s, step_s):
                scans.append({"t": t + k * S, "motion": "MOVING", "cells": cells})
            t += hop_s * S
    return scans


def export_doc(device: str, sessions: list[dict]) -> dict:
    return {"format": intake.FORMAT, "app_version": "test", "device": {"id": device, "model": "test"},
            "sessions": sessions}


def session(sid: str, start: int, scans: list[dict], marks: list[dict] = (), mode="trip") -> dict:
    return {"id": sid, "mode": mode, "started_at": start, "ended_at": max(s["t"] for s in scans), "scans": scans,
            "marks": list(marks)}


class PipelineTest(unittest.TestCase):
    def setUp(self):
        self._tmp = tempfile.TemporaryDirectory()
        self.tmp = Path(self._tmp.name)
        self.conn = make_db(self.tmp)
        self.n = 0

    def tearDown(self):
        self.conn.close()
        self._tmp.cleanup()

    def submit(self, doc: dict) -> intake.ImportResult:
        self.n += 1
        path = self.tmp / f"export{self.n}.json"
        path.write_text(json.dumps(doc), encoding="utf-8")
        return intake.import_file(self.conn, path)

    def test_mixed_identifiers_and_formats(self):
        valid = session("Legacy", T0, [{"t": T0}])
        bad = [dict(valid, id=x) for x in (None, "", " ", 1, False, {}, [])] + [{}]
        for fmt in (intake.FORMAT, "metroyab.export.v1"):
            sid = "Legacy" if fmt == intake.FORMAT else "legacy"
            doc = export_doc("device-1", bad + [dict(valid, id=sid)] * 2) | {"format": fmt}
            result = self.submit(doc)
            self.assertEqual((1, 1, len(bad)), (result.sessions, result.scans, result.skipped["invalid session id"]))
            self.assertEqual(self.submit(doc).status, "duplicate")
            self.assertEqual(self.conn.execute("SELECT format FROM import_batch ORDER BY id DESC").fetchone()[0], fmt)
        for fmt in (None, "future", [], 2):
            self.assertEqual("rejected", self.submit(dict(doc, format=fmt)).status)
        del doc["format"]
        self.assertEqual("rejected", self.submit(doc).status)

    def test_identity_normalized_before_learning(self):
        for rat, maximum in intake.CELL_LIMITS.items():
            raw = dict(cell(42), rat=rat, pci=None, arfcn=None)
            for value in (None, -1, 2147483647, 9223372036854775807, maximum[0]+1):
                self.assertIsNone(intake._clean_cell(dict(raw, cid=value)))
            self.assertEqual(intake._clean_cell(raw)["cid"], 42)
            for slot in (0, 1):
                neighbor = dict(raw, slot=slot, cid=-1, pci=0, arfcn=0, reg=False)
                self.assertEqual(intake._clean_cell(neighbor)["slot"], slot)
                self.assertIsNone(intake._clean_cell(dict(neighbor, pci=maximum[1]+1)))
                self.assertIsNone(intake._clean_cell(dict(neighbor, arfcn=-1)))
        self.assertEqual(intake._clean_cell(dict(cell(42), rat="UMTS"))["rat"], "WCDMA")

    def test_mark_statistics_and_invalid_cell(self):
        mark = dict(t=T0, station_id=1, kind="arrived")
        marks = [mark] * 3 + [dict(mark, kind="confirm_yes"), dict(mark, station_id=-1)]
        scan = dict(t=T0, cells=[dict(cell(42), cid=-1, pci=None), cell(42)])
        doc = export_doc("device-1", [session("e38ce540-995b-479f-aa0a-c66a7efcd236", T0, [scan], marks)])
        result = self.submit(doc)
        self.assertEqual(2, self.conn.execute("SELECT COUNT(*) FROM mark").fetchone()[0])
        self.assertEqual((2, 2, 1, 1, 1), (result.marks, result.skipped["duplicate mark"],
                         result.skipped["bad mark"], result.cells, result.skipped["invalid cell identity"]))
        self.assertEqual(0, self.submit(doc).marks)

    def test_survey_street_radio_is_archived_but_not_trained(self):
        start = 1_797_439_581_547
        scans = ride(start, [(1, [cell(42)])])
        sample = session("street", start, scans, mode="survey")
        sample["events"] = [{"type": "detection_v1", "t": start, "detail": "raw_only=true mode=BRT"}]
        result = self.submit(export_doc("survey-phone", [sample]))
        self.assertEqual(len(scans) - 1, result.cells)
        self.assertEqual(len(scans), result.scans)

    def test_rejects_malformed_records_before_writing(self):
        valid_scan = {"t": T0, "cells": [cell(1001)]}
        valid = session("first", T0, [valid_scan])
        cases = [
            ([], "export: expected an object"),
            ({"format": intake.FORMAT, "device": []}, "export.device: expected an object"),
            (export_doc("device-1", {}), "export.sessions: expected an array"),
            (export_doc("device-1", [valid, None]), "export.sessions[1]: expected an object"),
            (export_doc("device-1", [valid | {"scans": [None]}]), ".scans[0]: expected an object"),
            (export_doc("device-1", [valid | {"scans": [valid_scan | {"cells": [[]]}]}]),
             ".cells[0]: expected an object"),
            (export_doc("device-1", [valid | {"scans": [valid_scan | {"gps": []}]}]),
             ".gps: expected an object"),
            (export_doc("device-1", [valid | {"marks": [None]}]), ".marks[0]: expected an object"),
            (export_doc("device-1", [valid | {"marks": [{"kind": {}}]}]), ".kind: expected a string"),
            (export_doc("device-1", [valid | {"events": "bad"}]), ".events: expected an array"),
            (export_doc("device-1", [valid | {"events": [{"detail": "\ud800"}]}]),
             ".detail: expected valid Unicode"),
            (export_doc("device-1", [valid | {"events": [{"value": 1 << 64}]}]),
             ".value: expected a finite number"),
        ]
        for doc, reason in cases:
            with self.subTest(reason=reason):
                result = self.submit(doc)
                self.assertEqual("rejected", result.status)
                self.assertIn(reason, next(iter(result.skipped)))
        for table in ("device", "import_batch", "session", "scan"):
            self.assertEqual(0, self.conn.execute(f"SELECT COUNT(*) FROM {table}").fetchone()[0])

    def test_import_continues_after_invalid_recordings(self):
        incoming, processed = self.tmp / "incoming", self.tmp / "processed"
        incoming.mkdir()
        (incoming / "01-invalid.json").write_text("[]", encoding="utf-8")
        compressed = gzip.compress(b"{}")
        (incoming / "02-truncated.gz").write_bytes(compressed[:-2])
        (incoming / "03-bad-deflate.gz").write_bytes(compressed[:10] + b"\xff" + compressed[11:])
        valid = export_doc("device-1", [session("legacy", T0, [{"t": T0, "cells": None}])])
        valid["format"] = "metroyab.export.v1"
        (incoming / "04-legacy.json").write_text(json.dumps(valid), encoding="utf-8")

        results = intake.import_incoming(self.conn, incoming, processed)

        self.assertEqual(["rejected", "rejected", "rejected", "imported"], [r.status for r in results])
        for unreadable in results[1:3]:
            self.assertIn("unreadable", next(iter(unreadable.skipped)))
        self.assertEqual(1, results[3].scans)
        self.assertTrue((processed / "04-legacy.json").is_file())
        self.assertEqual(["01-invalid.json", "02-truncated.gz", "03-bad-deflate.gz"],
                         sorted(f.name for f in incoming.iterdir()))

    def process(self, rounds: int = 2):
        for _ in range(rounds):
            labeling.run(self.conn)
            promote.run(self.conn)

    def status(self, cid: int, station: int) -> str | None:
        row = self.conn.execute("SELECT status FROM cell_station WHERE cid = ? AND station_id = ?",
                                (cid, station)).fetchone()
        return row[0] if row else None

    def admin_survey(self, device="admin-device-1", stations=(1, 3), day=0):
        start = T0 + day * DAY
        stops = [(st, [cell(1000 + st)]) for st in stations]
        scans = ride(start, stops)
        marks = []
        t = start
        for st in stations:
            marks.append({"t": t + 15 * S, "station_id": st, "kind": "arrived"})
            t += 120 * S
        self.submit(export_doc(device, [session(f"survey-{device}-{day}", start, scans, marks, "survey")]))
        self.conn.execute("UPDATE device SET role = 'admin' WHERE hash = ?", (device,))
        self.conn.commit()

    # ------------------------------------------------------------------ tests

    def test_admin_survey_verifies_immediately(self):
        self.admin_survey(stations=(1, 3))
        self.process()
        self.assertEqual(self.status(1001, 1), "verified")
        self.assertEqual(self.status(1003, 3), "verified")
        # scans while MOVING are never labeled, so the cell is not tied to the next station
        self.assertIsNone(self.status(1001, 3))

    def test_sandwich_labels_unknown_middle_station(self):
        self.admin_survey(stations=(1, 3))
        # A user rides A -> B -> C. B's cell (9002) is unknown.
        start = T0 + DAY
        scans = ride(start, [(1, [cell(1001)]), (2, [cell(9002)]), (3, [cell(1003)])])
        self.submit(export_doc("user-device-1", [session("ride-1", start, scans)]))
        self.process()
        method = self.conn.execute(
            "SELECT DISTINCT l.method, l.station_id FROM label l JOIN scan_cell c ON c.scan_id = l.scan_id "
            "WHERE c.cid = 9002").fetchall()
        self.assertEqual([tuple(m) for m in method], [("sandwich", 2)])
        # One user is not enough to ship it.
        self.assertEqual(self.status(9002, 2), "candidate")

    def test_consensus_promotes_crowd_mapping(self):
        self.admin_survey(stations=(1, 3))
        for i, day in enumerate((1, 1, 2)):
            start = T0 + day * DAY + i * 3_600_000
            scans = ride(start, [(1, [cell(1001)]), (2, [cell(9002)]), (3, [cell(1003)])])
            self.submit(export_doc(f"user-device-{i}", [session(f"ride-{i}", start, scans)]))
        self.process()
        self.assertEqual(self.status(9002, 2), "verified")

    def test_sandwich_rejects_non_metro_timing(self):
        self.admin_survey(stations=(1, 3))
        start = T0 + DAY
        # 15 s between "stations" is a car or a walk, not a metro hop.
        scans = ride(start, [(1, [cell(1001)]), (2, [cell(9002)]), (3, [cell(1003)])], hop_s=15)
        self.submit(export_doc("user-device-1", [session("ride-1", start, scans)]))
        self.process()
        self.assertIsNone(self.status(9002, 2))

    def test_mark_far_from_verified_cells_is_dropped(self):
        self.admin_survey(stations=(1, 3))
        self.process()
        # User stands where cell 1001 (station A) is heard but claims to be at F.
        start = T0 + DAY
        scans = ride(start, [(6, [cell(1001)])])
        marks = [{"t": start + 10 * S, "station_id": 6, "kind": "arrived"}]
        self.submit(export_doc("user-device-1", [session("cheat-1", start, scans, marks, "survey")]))
        stats = labeling.run(self.conn)
        self.assertEqual(stats.dropped_marks, 1)
        promote.run(self.conn)
        self.assertIsNone(self.status(1001, 6))

    def test_surface_noise_without_marks_teaches_nothing(self):
        # Random user with unknown cells everywhere and no known anchors.
        start = T0
        scans = ride(start, [(0, [cell(7001)]), (0, [cell(7002)]), (0, [cell(7003)])])
        self.submit(export_doc("user-device-1", [session("noise", start, scans)]))
        self.process()
        self.assertEqual(self.conn.execute("SELECT COUNT(*) FROM cell_station").fetchone()[0], 0)

    def test_far_apart_stations_become_conflict(self):
        self.admin_survey(device="admin-device-a", stations=(1,))
        # A second admin (or a mistake) maps the same cell at F, 5 hops away.
        start = T0 + DAY
        scans = ride(start, [(6, [cell(1001)])])
        self.submit(export_doc("admin-device-b", [session("s2", start, scans,
                                                   [{"t": start + 10 * S, "station_id": 6, "kind": "arrived"}])]))
        self.conn.execute("UPDATE device SET role = 'admin' WHERE hash = 'admin-device-b'")
        self.conn.commit()
        # Labeling must not drop the second mark for this test: cell 1001 isn't verified yet.
        labeling.run(self.conn)
        promote.run(self.conn)
        self.assertEqual(self.status(1001, 1), "conflict")
        self.assertEqual(self.status(1001, 6), "conflict")

    def test_single_admin_glimpse_of_a_neighbour_is_not_verified(self):
        start = T0
        # One scan only, with a neighbour (pci 77, arfcn 1850) heard once.
        scans = [{"t": start, "motion": "STILL", "cells": [cell(1001), cell(0, pci=77, reg=False)]}]
        self.submit(export_doc("admin-device-1", [session("s1", start, scans,
                                                          [{"t": start, "station_id": 1, "kind": "arrived"}])]))
        self.conn.execute("UPDATE device SET role = 'admin'")
        self.conn.commit()
        self.process(rounds=1)
        # One scan is not enough, even from an admin (could be a cell left over from the
        # previous station), for serving cells as well as neighbours.
        self.assertEqual(self.status(1001, 1), "candidate")
        row = self.conn.execute("SELECT status FROM neighbor_station WHERE pci = 77").fetchone()
        self.assertEqual(row[0], "candidate")

    def test_sandwich_skips_stations_trains_pass(self):
        # B (2) is under construction: A -> C is one stop, the unknown stop is D... no:
        # riding A, ?, D means the unknown stop is C, because the train does not stop at B.
        self.conn.execute("UPDATE route_stop SET service = 0 WHERE station_id = 2")
        self.conn.commit()
        self.admin_survey(stations=(1, 4))
        start = T0 + DAY
        scans = ride(start, [(1, [cell(1001)]), (3, [cell(9003)]), (4, [cell(1004)])])
        self.submit(export_doc("user-device-1", [session("ride-1", start, scans)]))
        self.process()
        self.assertEqual(self.status(9003, 3), "candidate")
        self.assertIsNone(self.status(9003, 2))

    def test_platform_line_is_inferred_from_neighbouring_marks(self):
        # Second line X: E(5) - C(3) ... C is an interchange; a mark at C after B is line t-1.
        self.conn.execute("INSERT INTO line (id, ref, network, name_fa, name_en, color) VALUES ('t-2', '2', 'test', 'خط ۲', 'Line 2', '#00FF00')")
        self.conn.execute("INSERT INTO route VALUES ('t-2:a', 't-2', 3, 'x', 'x')")
        self.conn.executemany("INSERT INTO route_stop (route_id, seq, station_id) VALUES ('t-2:a', ?, ?)",
                              [(0, 6), (1, 3)])
        self.conn.commit()
        graph = labeling.MetroGraph.load(self.conn)
        marks = [(10, 2, "arrived", None), (20, 3, "arrived", None), (30, 3, "arrived", None), (40, 6, "arrived", None)]
        inferred = labeling.infer_mark_lines(marks, graph)
        lines = [m[3] for m in inferred]
        self.assertEqual(inferred[1][4], "t-1:a")   # arriving at C from B = direction A -> F
        self.assertEqual(lines[1], "t-1")      # came from B on line 1
        self.assertIsNone(lines[2])            # t-2 route only goes 6 -> 3, not 3 -> 6

    def test_events_and_estimates_are_imported_and_reviewed(self):
        from metro_tools import review
        start = T0
        scans = [{"t": start, "motion": "STILL", "cells": [cell(1001)], "est_station_id": 1, "est_p": 0.9},
                 {"t": start + 3 * S, "motion": "STILL", "cells": []},                 # no coverage
                 {"t": start + 60 * S, "motion": "STILL", "cells": [cell(1001)]}]      # 57 s gap
        events = [{"t": start, "type": "start", "detail": "mode=TRIP"},
                  {"t": start + 1 * S, "type": "arrived", "station_id": 1, "value": 0.9},
                  {"t": start + 1 * S, "type": "ask", "station_id": 1},
                  {"t": start + 5 * S, "type": "feedback_yes", "station_id": 1},
                  {"t": start + 9 * S, "type": "screen_off"},
                  {"t": start + 9 * S, "type": "x" * 99}]                               # rejected
        r = self.submit(export_doc("user-device-1", [{**session("e-1", start, scans), "events": events}]))
        self.assertEqual((r.scans, r.events), (3, 5))
        self.assertEqual(self.conn.execute("SELECT est_station_id FROM scan WHERE t = ?", (start,)).fetchone()[0], 1)
        text = "\n".join(review.review(self.conn, "e-1"))
        self.assertIn("without any cell: 1", text)
        self.assertIn("57s", text)
        self.assertIn("1 right, 0 wrong -> 100% correct", text)

    def test_import_validation_and_duplicates(self):
        start = T0
        scans = [{"t": start, "motion": "STILL", "cells": [
            cell(1), {"mcc": "43", "mnc": "11", "rat": "LTE", "cid": 5},        # bad mcc
            {"mcc": "432", "mnc": "11", "rat": "LTE", "reg": False},              # no identity
        ]}, {"t": start - 10 * DAY, "motion": "STILL", "cells": [cell(2)]}]     # outside session
        doc = export_doc("user-device-1", [session("v-1", start, scans,
                                                   [{"t": start, "station_id": 999, "kind": "arrived"}])])
        first = self.submit(doc)
        self.assertEqual((first.status, first.scans, first.cells, first.marks), ("imported", 1, 1, 0))
        self.assertEqual(intake.import_file(self.conn, self.tmp / "export1.json").status, "duplicate")

    def test_app_export_uses_room_schema(self):
        self.admin_survey(stations=(1, 3))
        self.process()
        schema = {"version": 3, "entities": [
            {"tableName": "station", "createSql": "CREATE TABLE IF NOT EXISTS `${TABLE_NAME}` "
             "(`id` INTEGER NOT NULL, `name_fa` TEXT NOT NULL, PRIMARY KEY(`id`))",
             "fields": [{"columnName": "id"}, {"columnName": "name_fa"}], "indices": []},
            {"tableName": "cell_station", "createSql": "CREATE TABLE IF NOT EXISTS `${TABLE_NAME}` "
             "(`cid` INTEGER NOT NULL, `station_id` INTEGER NOT NULL, `p` REAL NOT NULL, "
             "PRIMARY KEY(`cid`, `station_id`))",
             "fields": [{"columnName": "cid"}, {"columnName": "station_id"}, {"columnName": "p"}], "indices": []},
            {"tableName": "meta", "createSql": "CREATE TABLE IF NOT EXISTS `${TABLE_NAME}` "
             "(`key` TEXT NOT NULL, `value` TEXT NOT NULL, PRIMARY KEY(`key`))",
             "fields": [{"columnName": "key"}, {"columnName": "value"}], "indices": []},
        ], "setupQueries": ["CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)"]}
        out = self.tmp / "app.db"
        info = app_export.build(self.conn, out, self.tmp / "app.meta.json", schema=schema, clock=lambda: 42)
        self.assertEqual(info["counts"], {"station": 6, "cell_station": 2})
        app = sqlite3.connect(out)
        self.assertEqual(app.execute("PRAGMA user_version").fetchone()[0], 3)
        self.assertEqual(app.execute("SELECT value FROM meta WHERE key = 'data_version'").fetchone()[0], "42")
        self.assertEqual(app.execute("SELECT p FROM cell_station WHERE cid = 1001").fetchone()[0], 1.0)
        app.close()


if __name__ == "__main__":
    unittest.main()


class TimetableTest(unittest.TestCase):
    def test_trips_collapse_into_patterns_mapped_to_routes(self):
        from metro_tools import official, timetable
        with tempfile.TemporaryDirectory() as tmp:
            conn = make_db(Path(tmp))
            official.SOURCE_LINE["testline"] = "t-1"
            rows = []
            for trip, start in ((1, 6 * 3600), (2, 6 * 3600 + 600)):
                for seq, (name, off) in enumerate((("B", 0), ("C", 120), ("D", 250))):
                    t = start + off
                    rows.append({"source": "testline", "sheet": "s", "day_type": "weekday", "trip": str(trip),
                                 "express": "0", "seq": str(seq), "station": name,
                                 "time": f"{t // 3600:02d}:{t % 3600 // 60:02d}:{t % 60:02d}"})
            counts = timetable.build(conn, rows)
            self.assertEqual(counts, {"patterns": 1, "pattern_stops": 3, "trips": 2})
            self.assertEqual(conn.execute("SELECT route_id FROM tt_pattern").fetchone()[0], "t-1:a")
            self.assertEqual([r[0] for r in conn.execute("SELECT offset_s FROM tt_pattern_stop ORDER BY seq")],
                             [0, 120, 250])
            conn.close()

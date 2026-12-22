"""Synthetic fixtures only. No device, network or production records required."""
import json
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

from recording_inspect import select, endpoints
from recording_pull import pull
from ride_compare import compare
from ride_report import report


class ReplayChecks(unittest.TestCase):
    def setUp(self):
        self.session = dict(started_at=1, scans=[dict(t=2, cells=[], gps=dict(age_ms=10001))],
                            marks=[dict(t=3, station_id=2, kind="arrived")], events=[])
        self.doc = dict(format="metromax.export.v1", sessions=[self.session])

    def test_select_latest_and_explicit(self):
        self.doc["sessions"].append(dict(self.session, started_at=0))
        raw = json.dumps(self.doc)
        self.assertEqual(select(raw)["sessions"], [self.session])
        self.assertEqual(select(raw, 1)["sessions"][0]["started_at"], 0)

    def test_bad_order(self):
        self.session["scans"].append(dict(t=1))
        with self.assertRaises(ValueError):
            select(json.dumps(self.doc))

    def test_no_injection(self):
        request = dict(type="trip_set", detail="origin=42 alarm=1", station_id=4)
        self.session["events"] = [dict(type="arrived"), request]
        self.assertEqual(endpoints(self.session), (None, None))
        self.session["events"] = [request]
        self.assertEqual(endpoints(self.session), (42, 4))

    def test_late_mark_and_duplicate_end(self):
        rows = [(70000, "scan", 2, ""), (70000, "end", 2, "<x>")]
        summary = compare(self.session, [rows, rows + rows], 2)
        self.assertEqual(summary["after"]["missed"], [2])
        self.assertFalse(summary["arrived"])
        self.assertEqual(summary["stale"], 1)
        with tempfile.TemporaryDirectory() as tmp:
            report(Path(tmp), dict(summary, origin=1, destination=2, edition="admin"), [rows, rows])
            self.assertNotIn("<x>", (Path(tmp) / "report.html").read_text(encoding="utf8"))

    @patch("recording_pull.subprocess.check_output", return_value="a\tdevice\nb\tdevice")
    def test_ambiguous_device(self, adb):
        with self.assertRaises(ValueError):
            pull()
        adb.assert_called_once()

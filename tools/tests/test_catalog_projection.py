"""Release contract, direction and owner-workbook regression checks."""

import gzip
import json
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

from metro_tools.brt import review, transfers
from openpyxl import load_workbook
from publish.reference_catalog import FIELDS, canonical_text, collect, mobile, network, revision, sha


class CatalogTests(unittest.TestCase):
    def test_mobile_projection(self):
        version, tables = network()
        projection = json.loads(gzip.decompress(mobile(version, tables)))
        self.assertEqual(len(projection), 13)
        self.assertEqual(set(projection), set(FIELDS))
        with self.assertRaises(ValueError):
            mobile(version, {**tables, "Poi": []})
        with self.assertRaises(ValueError):
            mobile(version + 1, tables)
        tables["station"]["columns"].append("private_field")
        with self.assertRaises(ValueError):
            mobile(version, tables)

    def test_canonical_catalog_is_repeatable_and_lf(self):
        version, parts = collect()
        active = json.loads(parts["source/transfers"])
        reviewed = json.loads(parts["source/interchange_review"])
        self.assertEqual(137, len(active))
        self.assertEqual({review.key(r) for r in active}, {review.key(r) for r in reviewed if r["approved"]})
        self.assertTrue(all(int(r["enter"]) == int(r["exit"]) == 1 for r in active))
        source = json.loads(parts["source/source_map"])
        self.assertEqual({"101130"}, {r["logical_id"] for r in source if r["station_id"] in {"101130", "101152"}})
        again = collect()
        self.assertEqual(parts, again[1])
        self.assertEqual(revision(version, parts), revision(*again))
        for name, payload in parts.items():
            if name.startswith("asset/") and not name.startswith("asset/map/"):
                self.assertEqual(payload, canonical_text(payload))
                self.assertNotIn(b"\r\n", payload)
        tables = network()[1]
        packed = mobile(version, tables)
        self.assertEqual(packed, mobile(version, tables))
        raw = gzip.decompress(packed)
        self.assertEqual(raw, gzip.decompress(mobile(version, network()[1])))
        self.assertEqual(sha(raw), sha(gzip.decompress(packed)))

    def test_digest_binds_each_part_and_version(self):
        parts = {"a": b"1", "b": b"2"}
        digest = revision(1, parts)
        self.assertEqual(digest, revision(1, dict(reversed(list(parts.items())))))
        self.assertNotEqual(digest, revision(2, parts))
        self.assertNotEqual(digest, revision(1, {"a": b"1"}))

    def test_direction_is_bound_to_physical_platform(self):
        row = dict(transfers.approved_rows()[0], direction="R", platform_id="105429")
        with patch.object(transfers, "approved_rows", return_value=[row]):
            self.assertFalse(transfers.approved_pair(142, "103", {"B": (105429,), "R": (105427,)}))
        with self.assertRaises(ValueError):
            review.validate([row], {142}, {(105429, "brt-3", "B")})

    def test_nearest_and_workbook(self):
        outside = []
        rows = review.candidates(outside)
        self.assertTrue(all(0 <= r["metres"] <= 600 for r in rows))
        self.assertTrue(all(r[6] > 600 for r in outside))
        nearest = {}
        for r in rows:
            if r["primary"]:
                k = (r["line_id"], r["logical_id"], r["nearest"])
                self.assertEqual(nearest.setdefault(r["metro_id"], k), k)
        self.assertTrue(all(nearest[r["metro_id"]][2] <= r["metres"] for r in rows))
        self.assertEqual(
            {review.key(r) for r in rows if r["approved"]},
            {review.key(r) for r in transfers.approved_rows()},
        )
        with tempfile.TemporaryDirectory() as folder:
            out = Path(folder) / "review.xlsx"
            review.workbook(out)
            book = load_workbook(out)
            detail = book["بررسی سکوها"]
            self.assertEqual(detail.max_row, len(rows) + 1)
            self.assertEqual(book.worksheets[0].max_row, len(nearest) + 1)
            self.assertTrue(all(c.hyperlink for c in detail["G"][1:]))
            book.close()
            with self.assertRaises(FileExistsError):
                review.workbook(out)

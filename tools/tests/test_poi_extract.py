"""POI extract: 908 rows, id 0, read-only, shared coordinates stay separate."""
import hashlib
import sqlite3
import tempfile
import unittest
from pathlib import Path

try:
    from tools.poi_extract import extract, normalize_name, open_poi
except ImportError:
    from poi_extract import extract, normalize_name, open_poi

REPO = Path(__file__).resolve().parents[2]
DB = REPO / "data/BRT_and_BUS_Tehran/old_database_2024"


class PoiExtractTest(unittest.TestCase):
    def test_normalize_arabic_and_digits(self):
        self.assertEqual(normalize_name("بيمارستان امام خميني (ره)"), normalize_name("بیمارستان امام خمینی"))
        self.assertEqual(normalize_name("منطقه ۱۲"), normalize_name("منطقه 12"))
        self.assertEqual(normalize_name("  پاساژ  علاالدین "), normalize_name("پاساژ علاالدین"))

    def test_read_only_source(self):
        before = hashlib.sha256(DB.read_bytes()).hexdigest()
        conn = open_poi(DB)
        try:
            n = conn.execute("SELECT COUNT(*) FROM Poi").fetchone()[0]
            self.assertEqual(908, n)
            with self.assertRaises(sqlite3.OperationalError):
                conn.execute("DELETE FROM Poi")
        finally:
            conn.close()
        self.assertEqual(before, hashlib.sha256(DB.read_bytes()).hexdigest())
        self.assertFalse(Path(str(DB) + "-wal").exists())
        self.assertFalse(Path(str(DB) + "-shm").exists())

    def test_extract_counts_and_id_zero(self):
        with tempfile.TemporaryDirectory() as tmp:
            out = Path(tmp)
            summary = extract(DB, out)
            self.assertEqual(908, summary["rows"])
            self.assertEqual(887, summary["unique_raw_names"])
            self.assertEqual(710, summary["unique_coords"])
            self.assertTrue(summary["id_zero"])
            self.assertEqual(0, summary["duplicate_ids"])
            self.assertEqual(0, summary["empty_names"])
            self.assertEqual(0, summary["empty_coords"])
            raw = (out / "poi_raw.csv").read_text(encoding="utf-8-sig")
            self.assertIn("اداره آگاهی مرکز", raw)
            shared = (out / "poi_shared_coordinates.csv").read_text(encoding="utf-8-sig")
            self.assertIn("بیمارستان نجمیه", shared)
            self.assertIn("وزارت بهداشت", shared)
            # Shared coordinates are listed, not merged into one place.
            self.assertGreaterEqual(shared.count("35.69511654"), 4)

    def test_second_run_is_identical(self):
        with tempfile.TemporaryDirectory() as tmp:
            a, b = Path(tmp) / "a", Path(tmp) / "b"
            extract(DB, a)
            extract(DB, b)
            for name in ("poi_raw.csv", "poi_normalized.csv", "poi_shared_coordinates.csv"):
                self.assertEqual((a / name).read_bytes(), (b / name).read_bytes())


if __name__ == "__main__":
    unittest.main()

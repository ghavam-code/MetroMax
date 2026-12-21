"""Quota arithmetic of tools/db_quota.py; no live database."""
import unittest

from db_quota import (
    FREE_DATABASE_BYTES,
    format_size,
    percent_used,
    remaining,
    report_text,
)


class QuotaMathTest(unittest.TestCase):
    def test_remaining_stops_at_zero(self):
        self.assertEqual(remaining(100, 500), 400)
        self.assertEqual(remaining(500, 500), 0)
        self.assertEqual(remaining(800, 500), 0)

    def test_percent_and_format(self):
        self.assertEqual(percent_used(FREE_DATABASE_BYTES // 2, FREE_DATABASE_BYTES), 50.0)
        self.assertEqual(format_size(512), "512 bytes")
        self.assertTrue(format_size(2 * 1024 * 1024).endswith("MB"))

    def test_report_names_remaining_quota(self):
        text = report_text({
            "current_database": "postgres",
            "current_database_bytes": 10 * 1024 * 1024,
            "cluster_bytes": 12 * 1024 * 1024,
            "wal_bytes": 1024 * 1024,
            "storage_bytes": 0,
            "storage_files": 0,
            "read_only": "off",
            "tables": [{"name": "public.scans", "bytes": 1024}],
            "free_database_bytes": FREE_DATABASE_BYTES,
            "remaining_database_bytes": remaining(12 * 1024 * 1024, FREE_DATABASE_BYTES),
            "database_percent": percent_used(12 * 1024 * 1024, FREE_DATABASE_BYTES),
            "free_storage_bytes": 1024 * 1024 * 1024,
            "remaining_storage_bytes": 1024 * 1024 * 1024,
            "free_disk_bytes": 2 * 1024 * 1024 * 1024,
        })
        self.assertIn("remaining", text)
        self.assertIn("public.scans", text)
        self.assertNotIn("password", text.lower())
        self.assertTrue(text.isascii())


if __name__ == "__main__":
    unittest.main()

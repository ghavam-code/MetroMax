"""Offline tests for the evidence and Android readback format."""
import unittest

from cell_release import distribution, fingerprint_cells


class CellReleaseTest(unittest.TestCase):
    def test_shared_station_keeps_real_counts(self):
        a = [94, 1, "tehran-3", None]
        b = [136, 28, "tehran-7", "tehran-7:7705643"]
        rows = distribution([b, a])
        self.assertEqual(rows, [[94, 1 / 29, *a[1:]], [136, 28 / 29, *b[1:]]])
        self.assertEqual(distribution([b]), [[136, 1, *b[1:]]])
        self.assertEqual(distribution([]), [])
        with self.assertRaises(ValueError):
            distribution([a, a])
        with self.assertRaises(ValueError):
            distribution([[94, 0, "tehran-3", None]])

    def test_android_digest(self):
        row = ["432", "11", "LTE", 24760590, 94, 1 / 29, 1, "tehran-3", None]
        self.assertEqual(fingerprint_cells([row]),
                         "8809798541dd0439684f40206f0ef40c5a20f9e4c82a139204c62f239e8541db")
        self.assertNotEqual(fingerprint_cells([]), fingerprint_cells([row]))


if __name__ == "__main__":
    unittest.main()

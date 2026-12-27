"""Wire format and path constraints shared with AssetPackageTest."""
from hashlib import sha256
from pathlib import Path
import sys
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "publish"))
from asset_packages import message, MAX_BYTES


class DeliveryTests(unittest.TestCase):
    def test_metadata_is_bound_to_content(self):
        data = b"{}"
        self.assertEqual("metromax-asset-v1|guide/stories.json|100|2|162|2|" + sha256(data).hexdigest(),
                         message("guide/stories.json", 100, 2, 162, data))

    def test_unknown_paths_and_invalid_sizes(self):
        for path in ("../guide/stories.json", "map/other.bin", "map/tehran.bin/..", "database/metro.db"):
            with self.assertRaises(ValueError):
                message(path, 1, 1, 162, b"x")
        for payload in (b"", bytes(MAX_BYTES + 1)):
            with self.assertRaises(ValueError):
                message("map/tehran.bin", 1, 1, 162, payload)
        with self.assertRaises(ValueError):
            message("map/tehran.bin", 1, 0, 162, b"x")

    def test_order_survives_payload_edits_and_appends_new_keys(self):
        from asset_order import arrange, ordering
        source = [{"s": 4, "text": "first"}, {"s": 2, "text": "second"}]
        order = ordering({"places": [], "facilities": []}, {"stories": source}, [])
        rows = [{"s": 1}, {"s": 2}, {"s": 4, "text": "edited"}]
        arrange(order, "stories", rows)
        self.assertEqual([4, 2, 1], [row["s"] for row in rows])

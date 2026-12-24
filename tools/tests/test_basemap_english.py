"""Packed city maps keep MBM1 roads and Persian labels; English is an optional trailer."""
from __future__ import annotations

import struct
import tempfile
import unittest
import zlib
from pathlib import Path

from metro_tools import basemap


def _pack_old(path: Path, places: list[tuple[int, int, int, str]]) -> None:
    body = bytearray(struct.pack("<4sB", b"MBM1", 0))
    body += struct.pack("<I", len(places))
    for kind, x, y, name in places:
        raw = name.encode("utf-8")
        body += struct.pack("<Bii", kind, x, y) + struct.pack("<B", len(raw)) + raw
    path.write_bytes(zlib.compress(bytes(body), 9))


class BasemapEnglishTest(unittest.TestCase):
    def test_old_file_has_empty_english(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "city.bin"
            _pack_old(path, [(2, 10, 20, "تجریش")])
            places = basemap.unpack_places(path)
            self.assertEqual(places, [(2, 10, 20, "تجریش", "")])

    def test_english_trailer_keeps_persian_and_coordinates(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "city.bin"
            _pack_old(path, [(2, 10, 20, "تجریش"), (3, 11, 21, "ونک")])
            counts = basemap.with_english(path, ["Tajrish", ""])
            self.assertEqual(counts["english"], 1)
            places = basemap.unpack_places(path)
            self.assertEqual(places[0], (2, 10, 20, "تجریش", "Tajrish"))
            self.assertEqual(places[1], (3, 11, 21, "ونک", ""))
            again = basemap.with_english(path, ["Tajrish", "Vanak"])
            self.assertEqual(again["english"], 2)
            self.assertEqual(basemap.unpack_places(path)[1][4], "Vanak")

    def test_english_label_does_not_invent_latin(self):
        self.assertEqual("Tajrish", basemap.english_label({"name": "تجریش", "name:en": "Tajrish"}))
        self.assertEqual("", basemap.english_label({"name": "تجریش"}))
        self.assertEqual("Vanak", basemap.english_label({"name": "Vanak"}))


if __name__ == "__main__":
    unittest.main()

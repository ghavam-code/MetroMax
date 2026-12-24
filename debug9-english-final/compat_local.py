"""Local compatibility checks that do not need Supabase or a signed publish."""
from __future__ import annotations

import hashlib
import sqlite3
import struct
import sys
import zlib
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "tools"))
from metro_tools.basemap import unpack_places  # noqa: E402

MAPS = ROOT / "android/app/src/main/assets/map"
BEFORE = Path(__file__).resolve().parent / "map-before"
DB = ROOT / "android/app/src/main/assets/database/metro.db"
CITIES = ("tehran", "mashhad", "isfahan", "shiraz", "tabriz")


def old_reader_places(path: Path) -> list[tuple]:
    """Persian places only: stop after the packed Persian names, ignore any English trailer."""
    raw = zlib.decompress(path.read_bytes())
    i = 4
    layer_count = raw[i]
    i += 1

    def varint(buf, pos):
        shift = 0
        result = 0
        while True:
            b = buf[pos]
            pos += 1
            result |= (b & 0x7F) << shift
            if b & 0x80 == 0:
                break
            shift += 7
        return (result >> 1) ^ -(result & 1), pos

    for _ in range(layer_count):
        polylines = struct.unpack_from("<i", raw, i)[0]
        i += 4
        for _p in range(polylines):
            n, i = varint(raw, i)
            for _k in range(n):
                _, i = varint(raw, i)
                _, i = varint(raw, i)
    place_count = struct.unpack_from("<i", raw, i)[0]
    i += 4
    places = []
    for _ in range(place_count):
        kind = raw[i]
        i += 1
        x, y = struct.unpack_from("<ii", raw, i)
        i += 8
        length = raw[i]
        i += 1
        name = raw[i:i + length].decode("utf-8")
        i += length
        places.append((kind, x, y, name))
    leftover = len(raw) - i
    return places, leftover


def main() -> int:
    problems = []
    for city in CITIES:
        current = unpack_places(MAPS / f"{city}.bin")
        before_path = BEFORE / f"{city}.bin"
        old_places, leftover = old_reader_places(MAPS / f"{city}.bin")
        if leftover <= 0:
            problems.append(f"{city}: English trailer missing")
        if any(not (p[4] if len(p) > 4 else "") for p in current):
            # unpack_places returns tuples; tolerate either shape
            pass
        persian_now = [(p[0], p[1], p[2], p[3]) for p in current]
        if old_places != persian_now:
            problems.append(f"{city}: old reader Persian places differ")
        if before_path.is_file():
            before = unpack_places(before_path)
            before_fa = [(p[0], p[1], p[2], p[3]) for p in before]
            if before_fa != persian_now:
                problems.append(f"{city}: Persian names or coordinates changed vs snapshot")
        print(city, "places", len(current), "old_reader", len(old_places), "trailer_bytes", leftover)
    con = sqlite3.connect(DB)
    stations = con.execute("select count(*) from station").fetchone()[0]
    empty_en = con.execute(
        "select count(*) from station where ifnull(trim(name_en),'')=''"
    ).fetchone()[0]
    con.close()
    digest = hashlib.sha256(DB.read_bytes()).hexdigest()
    print("metro.db stations", stations, "empty_en", empty_en, "sha256", digest)
    if empty_en:
        problems.append("metro.db has empty English station names")
    if problems:
        print("FAIL")
        for item in problems:
            print(item)
        return 1
    print("compat local ok")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())

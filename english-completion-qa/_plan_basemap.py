"""Count packed basemap place names. Public map assets only."""
from __future__ import annotations

import re
import struct
import zlib
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
MAP = ROOT / "android/app/src/main/assets/map"
PERSIAN = re.compile(r"[\u0600-\u06FF]")


def read_varint(data: bytes, i: int) -> tuple[int, int]:
    shift = 0
    result = 0
    while True:
        b = data[i]
        i += 1
        result |= (b & 0x7F) << shift
        if b & 0x80 == 0:
            break
        shift += 7
    value = (result >> 1) ^ -(result & 1)
    return value, i


def read_int(data: bytes, i: int) -> tuple[int, int]:
    return struct.unpack_from("<i", data, i)[0], i + 4


def inspect(path: Path) -> dict:
    data = zlib.decompress(path.read_bytes())
    i = 0
    magic = data[i : i + 4]
    i += 4
    if magic != b"MBM1":
        return {"ok": False, "error": f"magic {magic!r}"}
    layer_count = data[i]
    i += 1
    for _ in range(layer_count):
        polylines, i = read_int(data, i)
        for _p in range(polylines):
            n, i = read_varint(data, i)
            for _n in range(n):
                _, i = read_varint(data, i)
                _, i = read_varint(data, i)
    place_count, i = read_int(data, i)
    persian = latin = empty = 0
    samples_fa, samples_en = [], []
    for _ in range(place_count):
        kind = data[i]
        i += 1
        _, i = read_int(data, i)
        _, i = read_int(data, i)
        ln = data[i]
        i += 1
        name = data[i : i + ln].decode("utf-8", "replace")
        i += ln
        if not name.strip():
            empty += 1
        elif PERSIAN.search(name):
            persian += 1
            if len(samples_fa) < 8:
                samples_fa.append(name)
        else:
            latin += 1
            if len(samples_en) < 8:
                samples_en.append(name)
    return {
        "ok": True,
        "places": place_count,
        "persian": persian,
        "latin": latin,
        "empty": empty,
        "samples_fa": samples_fa,
        "samples_en": samples_en,
        "packed_bytes": path.stat().st_size,
        "raw_bytes": len(data),
    }


def main() -> None:
    for path in sorted(MAP.glob("*.bin")):
        if path.name.endswith("_borders.bin") or path.name == "boundaries.bin":
            continue
        print(path.name, inspect(path))


if __name__ == "__main__":
    main()

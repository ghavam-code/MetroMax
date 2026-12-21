"""Read the app's packed city map (assets/map/*.bin) into roads and place names."""
from __future__ import annotations

import math
import struct
import zlib
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
MAPS = ROOT / "android" / "app" / "src" / "main" / "assets" / "map"

CITIES = {
    "tehran": (MAPS / "tehran.bin", 35.7, 51.4),
    "mashhad": (MAPS / "mashhad.bin", 36.30, 59.58),
    "isfahan": (MAPS / "isfahan.bin", 32.66, 51.66),
    "shiraz": (MAPS / "shiraz.bin", 29.62, 52.52),
    "tabriz": (MAPS / "tabriz.bin", 38.05, 46.29),
}


def _varint(buf: bytes, i: int) -> tuple[int, int]:
    shift = 0
    result = 0
    while True:
        b = buf[i]
        i += 1
        result |= (b & 0x7F) << shift
        if b & 0x80 == 0:
            break
        shift += 7
    return (result >> 1) ^ -(result & 1), i


def _i32(buf: bytes, i: int) -> tuple[int, int]:
    return struct.unpack_from("<i", buf, i)[0], i + 4


def load(slug: str):
    path, lat0, lon0 = CITIES[slug]
    raw = zlib.decompress(path.read_bytes())
    if raw[:4] != b"MBM1":
        raise ValueError(path.name)
    i = 5
    layers = []
    kx = 110_540.0 * math.cos(math.radians(lat0))
    for _ in range(raw[4]):
        count = struct.unpack_from("<I", raw, i)[0]
        i += 4
        polys = []
        for _n in range(count):
            n, i = _varint(raw, i)
            x = y = 0
            pts = []
            for _k in range(n):
                dx, i = _varint(raw, i)
                dy, i = _varint(raw, i)
                x += dx
                y += dy
                mx, my = x / 10.0, y / 10.0
                lat = lat0 - my / 110_540.0
                lon = lon0 + mx / kx
                pts.append((lat, lon))
            if len(pts) >= 2:
                polys.append(pts)
        layers.append(polys)
    places = []
    count = struct.unpack_from("<I", raw, i)[0]
    i += 4
    for _ in range(count):
        kind = raw[i]
        i += 1
        x, i = _i32(raw, i)
        y, i = _i32(raw, i)
        n = raw[i]
        i += 1
        name = raw[i:i + n].decode("utf-8")
        i += n
        lat = lat0 - y / 110_540.0
        lon = lon0 + x / kx
        places.append((kind, lat, lon, name))
    return layers, places


if __name__ == "__main__":
    for slug in CITIES:
        layers, places = load(slug)
        print(slug, [len(layer) for layer in layers], "places", len(places))

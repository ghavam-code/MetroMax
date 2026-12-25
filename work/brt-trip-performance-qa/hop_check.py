# -*- coding: utf-8 -*-
"""Synthetic distances for the hospital replay. No personal coordinates."""
import math
import sqlite3
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
DB = ROOT / "android" / "app" / "src" / "main" / "assets" / "database" / "metro.db"
OUT = Path(__file__).resolve().parent / "replay" / "results" / "hop-distances.txt"
METERS_PER_DEGREE_LAT = 110540.0


def distance_m(lat1, lon1, lat2, lon2):
    kx = METERS_PER_DEGREE_LAT * math.cos(math.radians((lat1 + lat2) / 2))
    dx = (lon2 - lon1) * kx
    dy = (lat2 - lat1) * METERS_PER_DEGREE_LAT
    return math.hypot(dx, dy)


def main():
    con = sqlite3.connect(f"file:{DB.as_posix()}?mode=ro", uri=True)
    rows = {
        sid: (lat, lon, name)
        for sid, lat, lon, name in con.execute(
            "select id, lat, lon, name_fa from station where id in (5064,5063,5062,142,101,5054,127)"
        )
    }
    con.close()
    lines = []
    for a, b in ((5064, 5063), (5063, 5062), (142, 101)):
        la, lo, na = rows[a]
        lb, lob, nb = rows[b]
        lines.append(f"{a}->{b} {na} -> {nb} {distance_m(la, lo, lb, lob):.1f} m")
    first = rows[5064]
    second = rows[5063]
    mid_lat = (first[0] + second[0]) / 2
    mid_lon = (first[1] + second[1]) / 2
    lines.append(f"mid 5064-5063 to 5064 {distance_m(mid_lat, mid_lon, first[0], first[1]):.1f} m")
    lines.append(f"mid 5064-5063 to 5063 {distance_m(mid_lat, mid_lon, second[0], second[1]):.1f} m")
    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text("\n".join(lines) + "\n", encoding="utf-8")
    print(OUT.read_text(encoding="utf-8"))


if __name__ == "__main__":
    main()

"""Check exported metro.db English coverage and unchanged ids/positions."""
from __future__ import annotations

import sqlite3
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
APP = ROOT / "android" / "app" / "src" / "main" / "assets" / "database" / "metro.db"
BACKUP = Path(r"D:\ALL_Code\_backups_26_Metro\metro_master-before-english-20261223-201522.db")
MASTER = ROOT / "data" / "metro_master.db"


def connect(path: Path) -> sqlite3.Connection:
    return sqlite3.connect(str(path))


def main() -> None:
    app = connect(APP)
    empty_st = app.execute(
        "SELECT COUNT(*) FROM station WHERE name_en IS NULL OR TRIM(name_en) = ''"
    ).fetchone()[0]
    empty_ln = app.execute(
        "SELECT COUNT(*) FROM line WHERE name_en IS NULL OR TRIM(name_en) = ''"
    ).fetchone()[0]
    empty_rt = app.execute(
        "SELECT COUNT(*) FROM route WHERE name_en IS NULL OR TRIM(name_en) = ''"
    ).fetchone()[0]
    stations = app.execute("SELECT COUNT(*) FROM station").fetchone()[0]
    routes = app.execute("SELECT COUNT(*) FROM route").fetchone()[0]
    master = connect(MASTER)
    official = master.execute(
        "SELECT COUNT(*) FROM tt_pattern WHERE source NOT LIKE 'estimate:%'"
    ).fetchone()[0]
    estimate = master.execute(
        "SELECT COUNT(*) FROM tt_pattern WHERE source LIKE 'estimate:%'"
    ).fetchone()[0]
    app_patterns = app.execute("SELECT COUNT(*) FROM tt_pattern").fetchone()[0]
    sample = app.execute(
        "SELECT id, name_fa, name_en FROM station WHERE id IN (60,76,145,201,1001,2001,3001,4001,5001,5202) ORDER BY id"
    ).fetchall()
    print("app stations", stations, "empty_en", empty_st)
    print("app lines", empty_ln)
    print("app routes", routes, "empty_en", empty_rt)
    print("tt official", official, "estimate", estimate, "app_patterns", app_patterns)
    print("samples", sample)

    if empty_st or empty_ln or empty_rt:
        raise SystemExit("empty English names remain")
    if official != 71:
        raise SystemExit(f"expected 71 official patterns, got {official}")

    backup = connect(BACKUP)
    old = {
        r[0]: r[1:]
        for r in backup.execute("SELECT id, name_fa, lat, lon, map_x, map_y FROM station")
    }
    new = {
        r[0]: r[1:]
        for r in master.execute("SELECT id, name_fa, lat, lon, map_x, map_y FROM station")
    }
    if set(old) != set(new):
        raise SystemExit("station ids changed")
    renamed = [i for i in old if old[i][0] != new[i][0]]
    moved = [i for i in old if old[i][1:] != new[i][1:]]
    print("master stations", len(new), "persian_renamed", len(renamed), "moved", len(moved))
    if renamed:
        print("renamed", renamed[:8])
        raise SystemExit("Persian names changed")
    if moved:
        print("moved sample", [(i, old[i], new[i]) for i in moved[:8]])
        raise SystemExit("station positions changed")

    old_rs = list(
        backup.execute("SELECT route_id, seq, station_id FROM route_stop ORDER BY route_id, seq")
    )
    new_rs = list(
        master.execute("SELECT route_id, seq, station_id FROM route_stop ORDER BY route_id, seq")
    )
    print("route_stop rows", len(old_rs), len(new_rs), "same", old_rs == new_rs)
    if old_rs != new_rs:
        raise SystemExit("route stop order changed")
    empty_master = master.execute(
        "SELECT COUNT(*) FROM station WHERE name_en IS NULL OR TRIM(name_en) = ''"
    ).fetchone()[0]
    print("master empty English", empty_master)
    if empty_master:
        raise SystemExit("master still has empty English names")
    print("export verify ok")


if __name__ == "__main__":
    main()

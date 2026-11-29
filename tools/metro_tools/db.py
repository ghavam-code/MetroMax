"""Opening and initialising the master SQLite database."""

import sqlite3
from contextlib import contextmanager
from pathlib import Path

from . import paths

_SCHEMA = Path(__file__).with_name("schema.sql")

# Columns added after the first release: (table, column, declaration).
# CREATE TABLE IF NOT EXISTS does not touch existing tables, so add them here.
_ADDED_COLUMNS = [
    ("scan", "motion_level", "REAL"),
    ("station", "map_x", "REAL"),
    ("station", "map_y", "REAL"),
    ("route_stop", "service", "INTEGER NOT NULL DEFAULT 1"),
    ("mark", "line_id", "TEXT"),
    ("label", "line_id", "TEXT"),
    ("cell_station", "line_id", "TEXT"),
    ("scan", "est_station_id", "INTEGER"),
    ("scan", "est_p", "REAL"),
    ("scan", "est_line_id", "TEXT"),
    ("label", "route_id", "TEXT"),
    ("cell_station", "route_id", "TEXT"),
    ("tt_pattern", "express", "INTEGER NOT NULL DEFAULT 0"),
    # GPS fix of the scan (BRT, Nov 2026).
    ("scan", "gps_lat", "REAL"),
    ("scan", "gps_lon", "REAL"),
    ("scan", "gps_acc", "REAL"),
    ("scan", "gps_speed", "REAL"),
    ("scan", "gps_age_ms", "INTEGER"),
    # Surface (ground-level) stations are placed by GPS as well as by cells; inactive lines and stations are hidden in the app.
    ("station", "surface", "INTEGER NOT NULL DEFAULT 0"),
    ("route_stop", "surface", "INTEGER NOT NULL DEFAULT 0"),
    ("station", "active", "INTEGER NOT NULL DEFAULT 1"),
    ("line", "active", "INTEGER NOT NULL DEFAULT 1"),
]


#: SQL condition on `station`: not a BRT stop. Metro-only tools (timetable, schematic
#: layout) look stations up by name, and BRT stops share many names with the metro's.
#: The Karaj city lines are left out the same way (their "طالقانی" is not Tehran's); a station shared with a
#: Tehran line (Golshahr) stays. Other cities' metros (import-neshan) are left out too.
_NOT_TEHRAN = "', '".join(("تندروی تهران", "متروی کرج", "متروی مشهد", "متروی اصفهان", "متروی شیراز", "متروی تبریز"))
METRO_STATION = ("(id NOT IN (SELECT rs.station_id FROM route_stop rs JOIN route r ON r.id = rs.route_id "
                 f"JOIN line l ON l.id = r.line_id WHERE l.network IN ('{_NOT_TEHRAN}')) "
                 "OR id IN (SELECT rs.station_id FROM route_stop rs JOIN route r ON r.id = rs.route_id "
                 f"JOIN line l ON l.id = r.line_id WHERE l.network NOT IN ('{_NOT_TEHRAN}')))")


def connect(path: Path = paths.MASTER_DB) -> sqlite3.Connection:
    path.parent.mkdir(parents=True, exist_ok=True)
    conn = sqlite3.connect(path)
    conn.row_factory = sqlite3.Row
    conn.execute("PRAGMA foreign_keys = ON")
    conn.executescript(_SCHEMA.read_text(encoding="utf-8"))
    _migrate(conn)
    return conn


def _migrate(conn: sqlite3.Connection) -> None:
    for table, column, decl in _ADDED_COLUMNS:
        existing = {r[1] for r in conn.execute(f"PRAGMA table_info({table})")}
        if column not in existing:
            conn.execute(f"ALTER TABLE {table} ADD COLUMN {column} {decl}")
    conn.commit()


@contextmanager
def transaction(conn: sqlite3.Connection):
    """Commit on success, roll back on any error."""
    try:
        yield conn
        conn.commit()
    except BaseException:
        conn.rollback()
        raise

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
]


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

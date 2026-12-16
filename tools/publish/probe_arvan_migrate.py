"""Probe Arvan (current online_db) + optional Supabase source sizes. Never prints passwords."""
from __future__ import annotations

import sys
from pathlib import Path

import psycopg

REPO = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(Path(__file__).resolve().parent))
from online_db import connect as arvan_online_connect  # noqa: E402
from supabase_source import connect as supabase_connect  # noqa: E402


def arvan_cfg() -> dict:
    text = (REPO / "database_abraarvan.txt").read_text(encoding="utf-8")
    lines = [line.strip() for line in text.splitlines()]
    cfg: dict = {}
    for i, line in enumerate(lines):
        if line == "User:" and i + 1 < len(lines):
            cfg["user"] = lines[i + 1]
        elif line == "Password:" and i + 1 < len(lines):
            cfg["password"] = lines[i + 1]
        elif line == "Host:" and i + 1 < len(lines):
            cfg["host"] = lines[i + 1]
        elif line == "Port:" and i + 1 < len(lines):
            cfg["port"] = int(lines[i + 1])
        elif line == "Database:" and i + 1 < len(lines):
            cfg["dbname"] = lines[i + 1]
    for key in ("user", "password", "host", "port", "dbname"):
        assert key in cfg, f"missing {key} in database_abraarvan.txt"
    return cfg


def main() -> None:
    ar = arvan_cfg()
    print("arvan", ar["host"], ar["dbname"], ar["user"], ar["port"])
    with psycopg.connect(
        host=ar["host"],
        port=ar["port"],
        dbname=ar["dbname"],
        user=ar["user"],
        password=ar["password"],
        sslmode="prefer",
        connect_timeout=20,
    ) as conn, conn.cursor() as cur:
        cur.execute("select version(), current_database(), current_user")
        ver, db, user = cur.fetchone()
        print("arvan_ok", db, user, ver.split(",")[0][:70])
        cur.execute(
            "select count(*) from information_schema.tables "
            "where table_schema='public' and table_type='BASE TABLE'"
        )
        print("arvan_public_tables", cur.fetchone()[0])

    with supabase_connect() as conn, conn.cursor() as cur:
        cur.execute(
            """
            select table_schema, count(*)
            from information_schema.tables
            where table_type='BASE TABLE'
              and table_schema not in ('pg_catalog','information_schema')
            group by 1 order by 1
            """
        )
        print("supabase_tables_by_schema")
        for schema, count in cur.fetchall():
            print(f"  {schema}: {count}")


if __name__ == "__main__":
    # Optional smoke: online_db.connect needs ONLINE_DB_PASSWORD in the environment.
    if "ONLINE_DB_PASSWORD" in __import__("os").environ or "SUPABASE_PASSWORD" in __import__("os").environ:
        with arvan_online_connect() as conn, conn.cursor() as cur:
            cur.execute("select current_database(), current_user")
            print("online_db_ok", cur.fetchone())
    main()

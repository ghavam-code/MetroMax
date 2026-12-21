"""Read-only report of the online Postgres size and the remaining Supabase free quota.

The password is taken from the environment or the owner's git-ignored database-connection.txt
and is never printed. Database size follows Supabase's own report query
(sum of pg_database_size); the free plan allows 500 MB of that per project.

    python tools/db_quota.py
    python tools/db_quota.py --json
"""
from __future__ import annotations

import argparse
import json
import os
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
REPO = HERE.parent
sys.path.insert(0, str(HERE))
sys.path.insert(0, str(HERE / "publish"))

from online_db import connect  # noqa: E402
from publish.with_password import password as file_password  # noqa: E402

# Free plan, as published by Supabase (pricing + database-size docs, Dec 2026).
FREE_DATABASE_BYTES = 500 * 1024 * 1024
FREE_STORAGE_BYTES = 1 * 1024 * 1024 * 1024
FREE_DISK_BYTES = 2 * 1024 * 1024 * 1024
TOP_TABLES = 8


def format_size(n: int) -> str:
    """Human size in 1024-based units, the same scale Postgres uses for MB."""
    n = int(n)
    if n >= 1024 ** 3:
        return f"{n / 1024 ** 3:.2f} GB"
    if n >= 1024 ** 2:
        return f"{n / 1024 ** 2:.2f} MB"
    if n >= 1024:
        return f"{n / 1024:.1f} KB"
    return f"{n} bytes"


def remaining(used: int, quota: int) -> int:
    """Bytes still inside the quota; zero once the quota is used up."""
    return max(0, int(quota) - int(used))


def percent_used(used: int, quota: int) -> float:
    if quota <= 0:
        return 0.0
    return 100.0 * int(used) / int(quota)


def ensure_password() -> None:
    """Fill SUPABASE_PASSWORD from the local file when the environment has none."""
    if os.environ.get("SUPABASE_PASSWORD"):
        return
    os.environ["SUPABASE_PASSWORD"] = file_password()


def _one(cur, sql: str, params=None):
    cur.execute(sql, params)
    return cur.fetchone()


def _optional(conn, cur, sql: str):
    """A size query that some roles cannot run; None means 'not available', not zero."""
    try:
        return _one(cur, sql)[0]
    except Exception as exc:
        conn.rollback()
        print(f"warning: {exc.__class__.__name__}: {str(exc).splitlines()[0][:160]}", file=sys.stderr)
        return None


def collect(conn) -> dict:
    """Live sizes from the open connection. Every query is a SELECT."""
    with conn.cursor() as cur:
        databases = []
        cur.execute(
            "select datname, pg_database_size(datname) from pg_database order by 2 desc"
        )
        for name, size in cur.fetchall():
            databases.append({"name": name, "bytes": int(size)})
        cluster = sum(row["bytes"] for row in databases)
        current_name, current_bytes = _one(
            cur, "select current_database(), pg_database_size(current_database())"
        )
        read_only = _one(cur, "show default_transaction_read_only")[0]
        wal = _optional(conn, cur, "select coalesce(sum(size), 0) from pg_ls_waldir()")
        storage = None
        storage_files = None
        if _one(cur, "select 1 from pg_namespace where nspname = 'storage'"):
            row = None
            try:
                row = _one(
                    cur,
                    "select coalesce(sum((metadata->>'size')::bigint), 0), count(*) "
                    "from storage.objects",
                )
            except Exception as exc:
                conn.rollback()
                print(
                    f"warning: {exc.__class__.__name__}: {str(exc).splitlines()[0][:160]}",
                    file=sys.stderr,
                )
            if row is not None:
                storage = int(row[0])
                storage_files = int(row[1])
        cur.execute(
            """
            select n.nspname || '.' || c.relname, pg_total_relation_size(c.oid)
            from pg_class c
            join pg_namespace n on n.oid = c.relnamespace
            where n.nspname not in ('pg_catalog', 'information_schema')
              and c.relkind in ('r', 'm')
            order by 2 desc
            limit %s
            """,
            (TOP_TABLES,),
        )
        tables = [{"name": name, "bytes": int(size)} for name, size in cur.fetchall()]
    used = cluster
    return {
        "current_database": current_name,
        "current_database_bytes": int(current_bytes),
        "cluster_bytes": cluster,
        "databases": databases,
        "wal_bytes": None if wal is None else int(wal),
        "storage_bytes": storage,
        "storage_files": storage_files,
        "read_only": read_only,
        "tables": tables,
        "free_database_bytes": FREE_DATABASE_BYTES,
        "remaining_database_bytes": remaining(used, FREE_DATABASE_BYTES),
        "database_percent": round(percent_used(used, FREE_DATABASE_BYTES), 2),
        "free_storage_bytes": FREE_STORAGE_BYTES,
        "remaining_storage_bytes": None if storage is None else remaining(storage, FREE_STORAGE_BYTES),
        "free_disk_bytes": FREE_DISK_BYTES,
    }


def report_text(data: dict) -> str:
    """English summary; Persian glyphs break in this Windows terminal."""
    used = data["cluster_bytes"]
    lines = [
        "MetroMax online database size",
        f"  current database ({data['current_database']}): {format_size(data['current_database_bytes'])}"
        f"  ({data['current_database_bytes']} bytes)",
        f"  all databases (Supabase size report): {format_size(used)}  ({used} bytes)",
        "Free database quota: "
        f"{format_size(data['free_database_bytes'])} per project",
        f"  used: {data['database_percent']:.2f}%",
        f"  remaining: {format_size(data['remaining_database_bytes'])}"
        f"  ({data['remaining_database_bytes']} bytes)",
    ]
    if data["storage_bytes"] is not None:
        lines.append(
            "Free file storage: "
            f"{format_size(data['free_storage_bytes'])}  "
            f"(now {format_size(data['storage_bytes'])} in {data['storage_files']} files; "
            f"remaining {format_size(data['remaining_storage_bytes'])})"
        )
    if data["wal_bytes"] is not None:
        disk_guess = used + data["wal_bytes"]
        lines.append(
            f"WAL on disk (separate from database size): {format_size(data['wal_bytes'])}"
        )
        lines.append(
            "Free-plan fixed disk: "
            f"{format_size(data['free_disk_bytes'])}  "
            f"(database + WAL now about {format_size(disk_guess)}; system files are extra)"
        )
    lines.append(f"default_transaction_read_only: {data['read_only']}")
    if data["tables"]:
        lines.append("Largest tables:")
        for row in data["tables"]:
            lines.append(f"  {row['name']}: {format_size(row['bytes'])}")
    lines.append(
        "Note: the subscription plan is not stored in Postgres; remaining space uses the published Free-plan quota."
    )
    return "\n".join(lines)


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Database size and remaining Supabase free quota")
    parser.add_argument("--json", action="store_true", help="machine-readable output")
    args = parser.parse_args(argv)
    ensure_password()
    with connect() as conn:
        data = collect(conn)
    if args.json:
        print(json.dumps(data, ensure_ascii=False, indent=2))
    else:
        print(report_text(data))
    return 0


if __name__ == "__main__":
    sys.exit(main())

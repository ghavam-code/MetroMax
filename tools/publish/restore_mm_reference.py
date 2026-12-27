"""Restore an mm_reference backup into a local PostgreSQL. Refuses remote hosts.

    python tools/publish/restore_mm_reference.py --backup backup/supabase-.../mm_reference --dsn postgresql://...
"""
from __future__ import annotations

import argparse
import hashlib
import json
from pathlib import Path
import os

import psycopg

LOCAL_HOSTS = {"localhost", "127.0.0.1", "::1"}


def refuse_remote(dsn: str) -> None:
    """Check libpq's effective routing fields before connecting, including URI overrides."""
    params = psycopg.conninfo.conninfo_to_dict(dsn)
    host = params.get("host", "").lower()
    addr = params.get("hostaddr", os.environ.get("PGHOSTADDR", ""))
    if (host not in LOCAL_HOSTS or (addr and addr not in {"127.0.0.1", "::1"})
            or params.get("service") or os.environ.get("PGSERVICE")):
        raise SystemExit("restore is allowed only on a local temporary PostgreSQL")


def apply_schema(cur) -> None:
    sql = Path(__file__).with_name("reference_catalog.sql").read_text(encoding="utf-8")
    cur.execute(sql)


def apply_dump(cur, sql: str) -> None:
    """Apply a dump even when foreign keys were listed before the referenced primary key."""
    cleaned = "\n".join(line for line in sql.splitlines() if not line.strip().startswith("--"))
    statements = [part.strip() for part in cleaned.split(";") if part.strip()]
    buckets = {"schema": [], "table": [], "pkey": [], "other": [], "index": [], "view": [], "rls": []}
    for statement in statements:
        upper = statement.upper()
        if upper.startswith("CREATE SCHEMA"):
            buckets["schema"].append(statement)
        elif upper.startswith("CREATE TABLE"):
            buckets["table"].append(statement)
        elif " PRIMARY KEY " in upper:
            buckets["pkey"].append(statement)
        elif upper.startswith("CREATE UNIQUE INDEX") or upper.startswith("CREATE INDEX"):
            if " PKEY " in upper or upper.endswith(" PKEY") or "_PKEY " in upper:
                continue
            buckets["index"].append(statement)
        elif " VIEW " in upper:
            buckets["view"].append(statement)
        elif " ROW LEVEL SECURITY" in upper or upper.startswith("CREATE POLICY"):
            buckets["rls"].append(statement)
        else:
            buckets["other"].append(statement)
    for group in ("schema", "table", "pkey", "other", "index", "view", "rls"):
        for statement in buckets[group]:
            cur.execute(statement)


def restore(backup: Path, dsn: str) -> dict:
    refuse_remote(dsn)
    manifest = json.loads((backup / "manifest.json").read_text(encoding="utf-8"))
    with psycopg.connect(dsn) as conn, conn.cursor() as cur:
        dumped = backup / "schema.sql"
        if dumped.is_file():
            apply_dump(cur, dumped.read_text(encoding="utf-8"))
        else:
            cur.execute("create schema if not exists mm_reference")
            apply_schema(cur)
        cur.execute("select digest from mm_reference.revision")
        existing = {row[0] for row in cur.fetchall()}
        for rev in manifest["revisions"]:
            if rev["digest"] in existing:
                continue
            cur.execute(
                "insert into mm_reference.revision(digest, data_version, created_at) values (%s,%s,%s)",
                (rev["digest"], rev["data_version"], rev["created_at"]),
            )
        for part in manifest["parts"]:
            path = backup / part["file"]
            data = path.read_bytes()
            digest = hashlib.sha256(data).hexdigest()
            if digest != part["sha256"] or len(data) != part["bytes"]:
                raise SystemExit(f"backup file corrupt: {part['name']}")
            cur.execute(
                """insert into mm_reference.part(revision, name, sha256, payload)
                   values (%s,%s,%s,%s)
                   on conflict (revision, name) do nothing""",
                (part["revision"], part["name"], part["sha256"], data),
            )
        conn.commit()
        cur.execute("select count(*) from mm_reference.revision")
        n_rev = cur.fetchone()[0]
        cur.execute("select revision, name, sha256, octet_length(payload), payload from mm_reference.part")
        rows = cur.fetchall()
        mismatches = []
        by_key = {(p["revision"], p["name"]): p for p in manifest["parts"]}
        for revision, name, digest_hex, size, payload in rows:
            data = bytes(payload)
            actual = hashlib.sha256(data).hexdigest()
            expected = by_key.get((revision, name))
            if (
                expected is None
                or actual != digest_hex
                or actual != expected["sha256"]
                or size != expected["bytes"]
                or data != (backup / expected["file"]).read_bytes()
            ):
                mismatches.append(name)
        cur.execute(
            "select count(*) from mm_reference.network_records where name='network/station'"
        )
        stations = cur.fetchone()[0]
    return {
        "revisions": n_rev,
        "parts": len(rows),
        "stations": stations,
        "mismatches": mismatches,
        "ok": not mismatches and n_rev == manifest["revision_count"] and len(rows) == manifest["part_count"],
    }


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--backup", type=Path, required=True)
    parser.add_argument("--dsn", required=True)
    args = parser.parse_args()
    result = restore(args.backup, args.dsn)
    print(json.dumps({k: v for k, v in result.items() if k != "mismatches"}, ensure_ascii=False))
    if result["mismatches"]:
        print("mismatches", len(result["mismatches"]))
        raise SystemExit(1)
    if not result["ok"]:
        raise SystemExit(1)


if __name__ == "__main__":
    main()

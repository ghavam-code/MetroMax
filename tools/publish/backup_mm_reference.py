"""Full private backup of schema mm_reference, including every payload byte.

Writes into the latest backup/supabase-* folder, or a new one. Prints no secrets
and no payload contents. Restore is a separate tool and must never target Supabase.
"""
from __future__ import annotations

import datetime as dt
import hashlib
import json
import os
import stat
import subprocess
from pathlib import Path

from online_db import connect

REPO = Path(__file__).resolve().parents[2]


def sha256_file(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as fh:
        for chunk in iter(lambda: fh.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def latest_or_new_backup() -> Path:
    folders = sorted((REPO / "backup").glob("supabase-*"))
    complete = [p for p in folders if (p / "counts.txt").is_file() and (p / "definitions.sql").is_file()]
    if complete:
        return complete[-1]
    out = REPO / "backup" / ("supabase-" + dt.datetime.now().strftime("%Y%m%d-%H%M"))
    out.mkdir(parents=True)
    return out


def lock_down(folder: Path) -> None:
    """Keep backup files readable only by the current Windows user."""
    try:
        os.chmod(folder, stat.S_IRWXU)
    except OSError:
        pass
    if os.name == "nt":
        user = os.environ.get("USERNAME") or os.environ.get("USER")
        if user:
            subprocess.run(
                ["icacls", str(folder), "/inheritance:r", "/grant:r", f"{user}:(OI)(CI)F"],
                check=False,
                capture_output=True,
            )


def schema_sql(cur) -> str:
    parts = [
        "-- mm_reference schema dump. No connection secrets.",
        "CREATE SCHEMA IF NOT EXISTS mm_reference;",
    ]
    cur.execute(
        """select c.relname, a.attname, pg_catalog.format_type(a.atttypid, a.atttypmod),
                  a.attnotnull, pg_get_expr(ad.adbin, ad.adrelid)
           from pg_class c
           join pg_namespace n on n.oid=c.relnamespace
           join pg_attribute a on a.attrelid=c.oid
           left join pg_attrdef ad on ad.adrelid=c.oid and ad.adnum=a.attnum
           where n.nspname='mm_reference' and c.relkind='r' and a.attnum>0 and not a.attisdropped
           order by c.relname, a.attnum"""
    )
    tables: dict[str, list[str]] = {}
    for table, column, typ, notnull, default in cur.fetchall():
        piece = f"    {column} {typ}"
        if default:
            piece += f" DEFAULT {default}"
        if notnull:
            piece += " NOT NULL"
        tables.setdefault(table, []).append(piece)
    for table, cols in tables.items():
        parts.append(f"CREATE TABLE IF NOT EXISTS mm_reference.{table} (\n" + ",\n".join(cols) + "\n);")
    cur.execute(
        """select pg_get_constraintdef(oid), conrelid::regclass::text, conname
           from pg_constraint
           where connamespace = 'mm_reference'::regnamespace
           order by conrelid::regclass::text, conname"""
    )
    constraints = list(cur.fetchall())
    constraints.sort(key=lambda row: (0 if row[0].startswith("PRIMARY KEY") else 1 if row[0].startswith("UNIQUE") else 2, row[1], row[2]))
    for definition, table, name in constraints:
        parts.append(f"ALTER TABLE {table} ADD CONSTRAINT {name} {definition};")
    cur.execute(
        """select indexdef || ';' from pg_indexes
           where schemaname='mm_reference' order by indexname"""
    )
    parts += [row[0] for row in cur.fetchall()]
    cur.execute(
        """select 'CREATE OR REPLACE VIEW mm_reference.' || viewname || ' AS ' || definition
           from pg_views where schemaname='mm_reference' order by viewname"""
    )
    parts += [row[0] for row in cur.fetchall()]
    cur.execute(
        """select pg_get_functiondef(p.oid) || ';'
           from pg_proc p join pg_namespace n on n.oid=p.pronamespace
           where n.nspname='mm_reference' order by p.proname"""
    )
    parts += [row[0] for row in cur.fetchall()]
    cur.execute(
        """select format('ALTER TABLE mm_reference.%I ENABLE ROW LEVEL SECURITY;', relname)
           from pg_class c join pg_namespace n on n.oid=c.relnamespace
           where n.nspname='mm_reference' and c.relkind='r' and c.relrowsecurity order by 1"""
    )
    parts += [row[0] for row in cur.fetchall()]
    cur.execute(
        """select format('CREATE POLICY %I ON mm_reference.%I AS %s FOR %s TO %s USING (%s) WITH CHECK (%s);',
                  policyname, tablename, permissive, cmd, array_to_string(roles, ','),
                  coalesce(qual, 'true'), coalesce(with_check, 'true'))
           from pg_policies where schemaname='mm_reference' order by tablename, policyname"""
    )
    parts += [row[0] for row in cur.fetchall()]
    cur.execute(
        """select grantee, privilege_type, table_name
           from information_schema.role_table_grants
           where table_schema='mm_reference'
           order by table_name, grantee, privilege_type"""
    )
    for grantee, priv, table in cur.fetchall():
        parts.append(f"-- GRANT {priv} ON mm_reference.{table} TO {grantee};")
    cur.execute(
        """select nspname, has_schema_privilege('anon', oid, 'usage'),
                  has_schema_privilege('authenticated', oid, 'usage')
           from pg_namespace where nspname='mm_reference'"""
    )
    row = cur.fetchone()
    if row:
        parts.append(f"-- schema usage anon={row[1]} authenticated={row[2]}")
    return "\n".join(parts) + "\n"


def payload_name(revision: str, name: str) -> Path:
    safe = name.replace("\\", "/").replace("..", "_")
    return Path(revision) / Path(*safe.split("/"))


def main() -> None:
    out_root = latest_or_new_backup()
    out = out_root / "mm_reference"
    payload_root = out / "payloads"
    payload_root.mkdir(parents=True, exist_ok=True)
    started = dt.datetime.now().isoformat(timespec="seconds")
    manifest = {
        "started_at": started,
        "schema": "mm_reference",
        "revisions": [],
        "parts": [],
        "files": [],
    }
    with connect() as conn, conn.cursor() as cur:
        (out / "schema.sql").write_text(schema_sql(cur), encoding="utf-8")
        cur.execute(
            "select digest, data_version, created_at from mm_reference.revision order by created_at, digest"
        )
        revisions = cur.fetchall()
        (out / "revisions.txt").write_text(
            "\n".join(f"{d}\t{v}\t{t.isoformat()}" for d, v, t in revisions) + "\n",
            encoding="utf-8",
        )
        for digest, version, created in revisions:
            manifest["revisions"].append(
                {"digest": digest, "data_version": version, "created_at": created.isoformat()}
            )
        cur.execute(
            """select revision, name, sha256, payload
               from mm_reference.part order by revision, name"""
        )
        parts = cur.fetchall()
        lines = []
        for revision, name, digest_hex, payload in parts:
            data = bytes(payload)
            actual = hashlib.sha256(data).hexdigest()
            if actual != digest_hex:
                raise SystemExit(f"payload hash mismatch {revision} {name}")
            rel = payload_name(revision, name)
            path = payload_root / rel
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(data)
            rec = {
                "revision": revision,
                "name": name,
                "sha256": digest_hex,
                "bytes": len(data),
                "file": str(Path("payloads") / rel).replace("\\", "/"),
            }
            manifest["parts"].append(rec)
            lines.append(f"{revision}\t{name}\t{digest_hex}\t{len(data)}")
        (out / "parts.txt").write_text("\n".join(lines) + "\n", encoding="utf-8")
        cur.execute("select count(*) from mm_reference.revision")
        n_rev = cur.fetchone()[0]
        cur.execute("select count(*) from mm_reference.part")
        n_part = cur.fetchone()[0]
        cur.execute("select coalesce(sum(octet_length(payload)),0) from mm_reference.part")
        n_bytes = cur.fetchone()[0]
    for path in sorted(out.rglob("*")):
        if path.is_file() and path.name != "manifest.json":
            manifest["files"].append(
                {
                    "path": str(path.relative_to(out)).replace("\\", "/"),
                    "bytes": path.stat().st_size,
                    "sha256": sha256_file(path),
                }
            )
    manifest.update(
        {
            "finished_at": dt.datetime.now().isoformat(timespec="seconds"),
            "revision_count": n_rev,
            "part_count": n_part,
            "payload_bytes": int(n_bytes),
        }
    )
    (out / "manifest.json").write_text(json.dumps(manifest, indent=2) + "\n", encoding="utf-8")
    lock_down(out_root)
    print(
        "backup",
        out_root.name,
        "revisions",
        n_rev,
        "parts",
        n_part,
        "payload_bytes",
        n_bytes,
        "at",
        manifest["finished_at"],
    )


if __name__ == "__main__":
    main()

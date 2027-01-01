"""Copies data/metro_master.db into the Supabase database under the readable names of schema_map.py.
Every table is dropped and refilled in one transaction (all or nothing), then row counts are compared.

    set SUPABASE_PASSWORD=...
    python tools/publish/migrate_to_supabase.py          # prints the SQL it would run (no connection)
    python tools/publish/migrate_to_supabase.py --yes    # does it
"""
import datetime as dt
import sqlite3
import sys
from pathlib import Path

from schema_map import APP_TABLES_SQL, TABLES

REPO = Path(__file__).resolve().parents[2]
MASTER = REPO / "data" / "metro_master.db"
PG_TYPE = {"ms": "timestamptz", "bool": "boolean"}


def q(s):
    return "'" + s.replace("'", "''") + "'"


def ddl():
    out = []
    for old, new, desc, public, pk, cols in TABLES:
        defs = [f"{c[1]} {PG_TYPE.get(c[2], c[2])}" for c in cols]
        if pk:
            defs.append(f"primary key ({', '.join(pk)})")
        out.append(f"drop table if exists public.{new} cascade")
        out.append(f"create table public.{new} (\n    " + ",\n    ".join(defs) + "\n)")
        out.append(f"comment on table public.{new} is {q(desc)}")
        for c in cols:
            out.append(f"comment on column public.{new}.{c[1]} is {q(c[3])}")
        # Row level security on every table: no policy = only the owner. Public tables: anyone may read, nobody may write.
        out.append(f"alter table public.{new} enable row level security")
        out.append(f"revoke all on public.{new} from public, anon, authenticated")
        if public:
            out.append(f'create policy "everyone may read" on public.{new} for select to anon, authenticated using (true)')
            out.append(f"grant select on public.{new} to anon, authenticated")
        else:
            out.append(f"revoke all on public.{new} from anon, authenticated")
    return out


def convert(value, kind):
    if value is None:
        return None
    if kind == "ms":
        return dt.datetime.fromtimestamp(value / 1000, dt.timezone.utc)
    if kind == "bool":
        return bool(value)
    return value


def main():
    statements = ddl()
    if "--yes" not in sys.argv:
        print(";\n".join(statements) + ";\n" + APP_TABLES_SQL)
        return
    from online_db import connect
    src = sqlite3.connect(MASTER)
    counts = {}
    with connect() as conn:
        with conn.transaction():
            with conn.cursor() as cur:
                for s in statements:
                    cur.execute(s)
                cur.execute(APP_TABLES_SQL)
                for old, new, _, _, _, cols in TABLES:
                    names = ", ".join(c[1] for c in cols)
                    rows = src.execute(f'select {", ".join(c[0] for c in cols)} from "{old}"').fetchall()
                    with cur.copy(f"copy public.{new} ({names}) from stdin") as copy:
                        for r in rows:
                            copy.write_row([convert(v, c[2]) for v, c in zip(r, cols)])
                    counts[new] = len(rows)
                    print(f"{old:18} -> {new:30} {len(rows)}")
        bad = 0
        with conn.cursor() as cur:
            for new, n in counts.items():
                cur.execute(f"select count(*) from public.{new}")
                online = cur.fetchone()[0]
                if online != n:
                    bad += 1
                    print("MISMATCH", new, n, online)
    print("all row counts match" if not bad else f"{bad} tables differ")
    sys.exit(1 if bad else 0)


if __name__ == "__main__":
    main()

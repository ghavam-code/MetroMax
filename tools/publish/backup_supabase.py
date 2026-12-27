"""Backs up the owner's tables of the Supabase database (schema public) into backup/supabase-<date-time>/:
one CSV per table (COPY ... TO STDOUT, with header) plus schema.sql (the table definitions and comments) and
counts.txt. No pg_dump needed.

    set SUPABASE_PASSWORD=...
    python tools/publish/backup_supabase.py
"""
import datetime as dt
from pathlib import Path

from psycopg import sql

from online_db import connect

REPO = Path(__file__).resolve().parents[2]


def main():
    out = REPO / "backup" / ("supabase-" + dt.datetime.now().strftime("%Y%m%d-%H%M"))
    out.mkdir(parents=True)
    with connect() as conn, conn.cursor() as cur:
        cur.execute("select table_name from information_schema.tables where table_schema='public' and table_type='BASE TABLE' order by 1")
        tables = [r[0] for r in cur.fetchall()]
    schema, counts = [], []
    for t in tables:
        last_error = None
        for attempt in range(3):
            try:
                with connect() as conn, conn.cursor() as cur:
                    ident = sql.Identifier("public", t)
                    quoted = ident.as_string(cur)
                    cur.execute("""select column_name, data_type, col_description(%s::regclass, ordinal_position)
                                   from information_schema.columns where table_schema='public' and table_name=%s order by ordinal_position""",
                                (quoted, t))
                    cols = cur.fetchall()
                    cur.execute("select obj_description(%s::regclass)", (quoted,))
                    schema.append(f"-- {cur.fetchone()[0] or ''}\ncreate table public.{t} (\n" +
                                  ",\n".join(f"    {c} {ty}  -- {d or ''}" for c, ty, d in cols) + "\n);\n")
                    with open(out / f"{t}.csv", "wb") as f, cur.copy(sql.SQL("copy {} to stdout with (format csv, header)").format(ident)) as copy:
                        for block in copy:
                            f.write(block)
                    cur.execute(sql.SQL("select count(*) from {}").format(ident))
                    counts.append(f"{t}\t{cur.fetchone()[0]}")
                last_error = None
                break
            except Exception as exc:
                last_error = exc
                schema[:] = [line for line in schema if f"create table public.{t} " not in line]
                counts[:] = [line for line in counts if not line.startswith(t + "\t")]
        if last_error:
            raise last_error
    (out / "schema.sql").write_text("\n".join(schema), encoding="utf-8")
    (out / "counts.txt").write_text("\n".join(counts) + "\n", encoding="utf-8")
    (out / "definitions.sql").write_text(definitions(), encoding="utf-8")
    print(out)
    print("\n".join(counts))


def definitions() -> str:
    """What a CSV cannot hold: functions, row security, policies, triggers, views and indexes."""
    queries = [
        """select pg_get_functiondef(p.oid) || ';' from pg_proc p join pg_namespace n on n.oid = p.pronamespace
           where n.nspname = 'public' and p.prokind in ('f', 'p') order by p.proname""",
        """select format('alter table public.%I enable row level security;', relname) from pg_class c
           join pg_namespace n on n.oid = c.relnamespace where n.nspname = 'public' and c.relkind = 'r' and c.relrowsecurity order by 1""",
        """select format('create policy %I on public.%I as %s for %s to %s using (%s) with check (%s);', policyname, tablename,
                  permissive, cmd, array_to_string(roles, ','), coalesce(qual, 'true'), coalesce(with_check, 'true'))
           from pg_policies where schemaname = 'public' order by tablename, policyname""",
        """select pg_get_triggerdef(t.oid) || ';' from pg_trigger t join pg_class c on c.oid = t.tgrelid
           join pg_namespace n on n.oid = c.relnamespace where n.nspname = 'public' and not t.tgisinternal""",
        "select format('create view public.%I as %s', viewname, definition) from pg_views where schemaname = 'public'",
        "select indexdef || ';' from pg_indexes where schemaname = 'public' and indexname not like '%%_pkey' order by 1",
    ]
    parts = []
    with connect() as conn, conn.cursor() as cur:
        for q in queries:
            cur.execute(q)
            parts += [r[0] for r in cur.fetchall()]
    return "\n\n".join(parts) + "\n"


if __name__ == "__main__":
    main()

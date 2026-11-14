"""Backs up the owner's tables of the Supabase database (schema public) into backup/supabase-<date-time>/:
one CSV per table (COPY ... TO STDOUT, with header) plus schema.sql (the table definitions and comments) and
counts.txt. No pg_dump needed.

    set SUPABASE_PASSWORD=...
    python tools/publish/backup_supabase.py
"""
import datetime as dt
from pathlib import Path

from pg_inventory import connect

REPO = Path(__file__).resolve().parents[2]


def main():
    out = REPO / "backup" / ("supabase-" + dt.datetime.now().strftime("%Y%m%d-%H%M"))
    out.mkdir(parents=True)
    with connect() as conn, conn.cursor() as cur:
        cur.execute("select table_name from information_schema.tables where table_schema='public' and table_type='BASE TABLE' order by 1")
        tables = [r[0] for r in cur.fetchall()]
        schema, counts = [], []
        for t in tables:
            cur.execute("""select column_name, data_type, col_description(('public.'||%s)::regclass, ordinal_position)
                           from information_schema.columns where table_schema='public' and table_name=%s order by ordinal_position""", (t, t))
            cols = cur.fetchall()
            cur.execute("select obj_description(('public.'||%s)::regclass)", (t,))
            schema.append(f"-- {cur.fetchone()[0] or ''}\ncreate table public.{t} (\n" +
                          ",\n".join(f"    {c} {ty}  -- {d or ''}" for c, ty, d in cols) + "\n);\n")
            with open(out / f"{t}.csv", "wb") as f, cur.copy(f"copy public.{t} to stdout with (format csv, header)") as copy:
                for block in copy:
                    f.write(block)
            cur.execute(f"select count(*) from public.{t}")
            counts.append(f"{t}\t{cur.fetchone()[0]}")
    (out / "schema.sql").write_text("\n".join(schema), encoding="utf-8")
    (out / "counts.txt").write_text("\n".join(counts) + "\n", encoding="utf-8")
    print(out)
    print("\n".join(counts))


if __name__ == "__main__":
    main()

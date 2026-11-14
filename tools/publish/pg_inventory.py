"""Lists what is in the Supabase PostgreSQL database (read-only). Credentials come from the owner's local file
database-connection.txt (excluded from git) via the environment, never from source code.

    set SUPABASE_PASSWORD=...   (or read from the file)
    python -I tools/publish/pg_inventory.py
"""
import os
import sys

import psycopg

HOST = "aws-1-ap-south-1.pooler.supabase.com"
PORT = 5432
DB = "postgres"
USER = "postgres.dhdfumrmiymbyfdnlois"


def connect():
    password = os.environ.get("SUPABASE_PASSWORD")
    if not password:
        sys.exit("set SUPABASE_PASSWORD first")
    return psycopg.connect(host=HOST, port=PORT, dbname=DB, user=USER, password=password, sslmode="require", connect_timeout=15)


def main():
    with connect() as conn, conn.cursor() as cur:
        cur.execute("select version()")
        print("server:", cur.fetchone()[0][:60])
        cur.execute(
            "select table_schema, table_name, table_type from information_schema.tables "
            "where table_schema not in ('pg_catalog','information_schema') order by 1,2"
        )
        rows = cur.fetchall()
        print(f"tables/views outside system schemas: {len(rows)}")
        for schema, name, kind in rows:
            cur.execute(f'select count(*) from "{schema}"."{name}"' if kind == "BASE TABLE" else "select 0")
            print(f"  {schema}.{name}  ({kind})  rows={cur.fetchone()[0]}")
        cur.execute("select nspname from pg_namespace where nspname not like 'pg_%' and nspname <> 'information_schema' order by 1")
        print("schemas:", [r[0] for r in cur.fetchall()])


if __name__ == "__main__":
    main()

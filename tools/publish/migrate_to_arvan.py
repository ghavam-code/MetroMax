"""Migrate public (+ metromax_private) schema/data from Supabase to Arvan Postgres.

Plan 1: PC tools only. Skips Supabase-only schemas (auth/storage/vault/cron/realtime).
Never prints passwords. Requires --yes to write.

    set SUPABASE_PASSWORD=...
    python tools/publish/migrate_to_arvan.py           # dry probe
    python tools/publish/migrate_to_arvan.py --yes      # migrate
"""
from __future__ import annotations

import argparse
import sys
import time
from pathlib import Path

import psycopg
from psycopg import sql

REPO = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(Path(__file__).resolve().parent))
from probe_arvan_migrate import arvan_cfg  # noqa: E402
from supabase_source import connect as supabase_connect  # noqa: E402

SCHEMAS = ("public", "metromax_private")
EXTENSIONS = ("uuid-ossp", "pgcrypto")
# Roles that exist only on Supabase; strip GRANT/OWNER to these on restore.
SKIP_ROLE_MARKERS = (
    "supabase_admin",
    "authenticated",
    "anon",
    "service_role",
    "authenticator",
    "dashboard_user",
    "supabase_auth_admin",
    "supabase_storage_admin",
    "supabase_functions_admin",
    "supabase_realtime_admin",
    "pgbouncer",
)


def arvan_connect():
    ar = arvan_cfg()
    return psycopg.connect(
        host=ar["host"],
        port=ar["port"],
        dbname=ar["dbname"],
        user=ar["user"],
        password=ar["password"],
        sslmode="prefer",
        connect_timeout=30,
    )


def table_list(cur, schema: str) -> list[str]:
    cur.execute(
        """
        select table_name
        from information_schema.tables
        where table_schema = %s and table_type = 'BASE TABLE'
        order by 1
        """,
        (schema,),
    )
    return [r[0] for r in cur.fetchall()]


def ensure_extensions(dst) -> None:
    with dst.cursor() as cur:
        for ext in EXTENSIONS:
            cur.execute(sql.SQL("create extension if not exists {}").format(sql.Identifier(ext)))
        dst.commit()
        print("extensions", ", ".join(EXTENSIONS))


def ensure_schema(dst, schema: str) -> None:
    if schema == "public":
        return
    with dst.cursor() as cur:
        cur.execute(sql.SQL("create schema if not exists {}").format(sql.Identifier(schema)))
        dst.commit()


def create_table_like(src, dst, schema: str, table: str) -> None:
    """Build CREATE TABLE from source columns + defaults + not null; primary key separate."""
    with src.cursor() as cur:
        cur.execute(
            """
            select column_name, data_type, udt_name, character_maximum_length,
                   is_nullable, column_default, numeric_precision, numeric_scale,
                   is_identity, identity_generation
            from information_schema.columns
            where table_schema = %s and table_name = %s
            order by ordinal_position
            """,
            (schema, table),
        )
        cols = cur.fetchall()
        cur.execute(
            """
            select a.attname
            from pg_index i
            join pg_attribute a on a.attrelid = i.indrelid and a.attnum = any(i.indkey)
            join pg_class c on c.oid = i.indrelid
            join pg_namespace n on n.oid = c.relnamespace
            where n.nspname = %s and c.relname = %s and i.indisprimary
            order by array_position(i.indkey, a.attnum)
            """,
            (schema, table),
        )
        pk = [r[0] for r in cur.fetchall()]

    def col_type(data_type, udt_name, char_len, num_prec, num_scale) -> str:
        if data_type == "USER-DEFINED":
            return udt_name
        if data_type == "ARRAY":
            # udt_name like _text -> text[]
            base = udt_name[1:] if udt_name.startswith("_") else udt_name
            return f"{base}[]"
        if data_type == "character varying":
            return f"varchar({char_len})" if char_len else "varchar"
        if data_type == "character":
            return f"char({char_len})" if char_len else "char"
        if data_type == "numeric" and num_prec is not None:
            if num_scale is not None:
                return f"numeric({num_prec},{num_scale})"
            return f"numeric({num_prec})"
        if data_type == "timestamp with time zone":
            return "timestamptz"
        if data_type == "timestamp without time zone":
            return "timestamp"
        if data_type == "time with time zone":
            return "timetz"
        if data_type == "double precision":
            return "double precision"
        return data_type

    pieces = []
    for (
        name,
        data_type,
        udt_name,
        char_len,
        nullable,
        default,
        num_prec,
        num_scale,
        is_identity,
        identity_generation,
    ) in cols:
        typ = col_type(data_type, udt_name, char_len, num_prec, num_scale)
        line = f'  "{name}" {typ}'
        # BY DEFAULT so binary COPY of existing ids succeeds; sequence is aligned after copy.
        if is_identity == "YES":
            line += " generated by default as identity"
        elif default is not None and "nextval(" not in default:
            line += f" default {default}"
        if nullable == "NO":
            line += " not null"
        pieces.append(line)
    if pk:
        pk_cols = ", ".join(f'"{c}"' for c in pk)
        pieces.append(f"  primary key ({pk_cols})")
    ddl = f'create table if not exists "{schema}"."{table}" (\n' + ",\n".join(pieces) + "\n);"
    with dst.cursor() as cur:
        cur.execute(ddl)
        dst.commit()


def copy_table(src, dst, schema: str, table: str) -> int:
    with src.cursor() as scur, dst.cursor() as dcur:
        dcur.execute(sql.SQL("truncate table {}.{} cascade").format(
            sql.Identifier(schema), sql.Identifier(table)
        ))
        with scur.copy(
            sql.SQL("copy {}.{} to stdout with (format binary)").format(
                sql.Identifier(schema), sql.Identifier(table)
            )
        ) as out_copy:
            with dcur.copy(
                sql.SQL("copy {}.{} from stdin with (format binary)").format(
                    sql.Identifier(schema), sql.Identifier(table)
                )
            ) as in_copy:
                for data in out_copy:
                    in_copy.write(data)
        dcur.execute(
            sql.SQL("select count(*) from {}.{}").format(
                sql.Identifier(schema), sql.Identifier(table)
            )
        )
        count = dcur.fetchone()[0]
        dst.commit()
        return count


def recreate_indexes(src, dst, schema: str) -> int:
    """Non-primary indexes only; skip those that already exist."""
    with src.cursor() as cur:
        cur.execute(
            """
            select indexname, indexdef
            from pg_indexes
            where schemaname = %s
              and indexname not like %s
            order by indexname
            """,
            (schema, "%_pkey"),
        )
        rows = cur.fetchall()
    ok = 0
    with dst.cursor() as cur:
        for name, ddl in rows:
            try:
                cur.execute(ddl)
                dst.commit()
                ok += 1
            except Exception as exc:
                dst.rollback()
                print(f"  index_skip {schema}.{name}: {type(exc).__name__}: {str(exc)[:120]}")
    return ok


def recreate_foreign_keys(src, dst, schema: str) -> int:
    with src.cursor() as cur:
        cur.execute(
            """
            select rel.relname, con.conname, pg_get_constraintdef(con.oid)
            from pg_constraint con
            join pg_class rel on rel.oid = con.conrelid
            join pg_namespace n on n.oid = rel.relnamespace
            where n.nspname = %s and con.contype = 'f'
            order by con.conname
            """,
            (schema,),
        )
        rows = cur.fetchall()
    ok = 0
    with dst.cursor() as cur:
        for table, name, definition in rows:
            ddl = f'alter table "{schema}"."{table}" add constraint "{name}" {definition};'
            try:
                cur.execute(ddl)
                dst.commit()
                ok += 1
            except Exception as exc:
                dst.rollback()
                print(f"  fk_skip {schema}.{name}: {type(exc).__name__}: {str(exc)[:120]}")
    return ok


def recreate_unique_checks(src, dst, schema: str) -> int:
    with src.cursor() as cur:
        cur.execute(
            """
            select rel.relname, con.conname, pg_get_constraintdef(con.oid), con.contype
            from pg_constraint con
            join pg_class rel on rel.oid = con.conrelid
            join pg_namespace n on n.oid = rel.relnamespace
            where n.nspname = %s and con.contype in ('u', 'c')
            order by rel.relname, con.conname
            """,
            (schema,),
        )
        rows = cur.fetchall()
    ok = 0
    with dst.cursor() as cur:
        for table, name, definition, _ctype in rows:
            ddl = f'alter table "{schema}"."{table}" add constraint "{name}" {definition};'
            try:
                cur.execute(ddl)
                dst.commit()
                ok += 1
            except Exception as exc:
                dst.rollback()
                print(f"  constraint_skip {schema}.{name}: {type(exc).__name__}: {str(exc)[:120]}")
    return ok


def sync_sequences(src, dst, schema: str) -> int:
    """Align identity/serial sequences on the destination with the source high-water mark."""
    with src.cursor() as cur:
        cur.execute(
            """
            select c.relname,
                   a.attname,
                   pg_get_serial_sequence(format('%%I.%%I', n.nspname, c.relname), a.attname) as seq
            from pg_class c
            join pg_namespace n on n.oid = c.relnamespace
            join pg_attribute a on a.attrelid = c.oid and a.attnum > 0 and not a.attisdropped
            where n.nspname = %s and c.relkind = 'r'
            """,
            (schema,),
        )
        rows = [(r[0], r[1], r[2]) for r in cur.fetchall() if r[2]]
    done = 0
    for table, column, seq_full in rows:
        seq_schema, seq_name = seq_full.split(".", 1) if "." in seq_full else (schema, seq_full)
        with src.cursor() as scur:
            scur.execute(
                sql.SQL("select last_value, is_called from {}").format(
                    sql.SQL(".").join([sql.Identifier(seq_schema), sql.Identifier(seq_name)])
                )
            )
            last_value, is_called = scur.fetchone()
        with dst.cursor() as dcur:
            # Destination identity columns already own a sequence; setval by column's sequence.
            dcur.execute(
                "select pg_get_serial_sequence(%s, %s)",
                (f"{schema}.{table}", column),
            )
            dst_seq = dcur.fetchone()[0]
            if not dst_seq:
                print(f"  seq_skip {schema}.{table}.{column}: no destination sequence")
                continue
            dcur.execute("select setval(%s::regclass, %s, %s)", (dst_seq, last_value, is_called))
            dst.commit()
            done += 1
    return done


def counts(conn, schema: str) -> dict[str, int]:
    out = {}
    with conn.cursor() as cur:
        for table in table_list(cur, schema):
            cur.execute(
                sql.SQL("select count(*) from {}.{}").format(
                    sql.Identifier(schema), sql.Identifier(table)
                )
            )
            out[table] = cur.fetchone()[0]
    return out


def migrate_schema(src, dst, schema: str, *, data: bool, finish: bool) -> None:
    with src.cursor() as cur:
        tables = table_list(cur, schema)
    print(f"\n=== schema {schema} ({len(tables)} tables) data={data} finish={finish} ===")
    ensure_schema(dst, schema)
    if data:
        print(f"=== creating {schema} ===")
        for table in tables:
            create_table_like(src, dst, schema, table)
            print(f"  table {schema}.{table}")
        print(f"=== copying {schema} ===")
        for table in tables:
            n = copy_table(src, dst, schema, table)
            print(f"  copy {schema}.{table}\t{n}")
    if finish:
        print(f"=== constraints/indexes/sequences {schema} ===")
        u = recreate_unique_checks(src, dst, schema)
        i = recreate_indexes(src, dst, schema)
        f = recreate_foreign_keys(src, dst, schema)
        s = sync_sequences(src, dst, schema)
        print(f"  unique/check={u} indexes={i} fks={f} sequences={s}")


def migrate(yes: bool, schemas: tuple[str, ...] = SCHEMAS, data: bool = True, finish: bool = True) -> None:
    ar = arvan_cfg()
    print("target", ar["host"], ar["dbname"], ar["user"])
    with supabase_connect() as src, arvan_connect() as dst:
        for schema in schemas:
            with src.cursor() as cur:
                tables = table_list(cur, schema)
            print(f"schema {schema}: {len(tables)} tables")
        if not yes:
            print("dry-run only; pass --yes to migrate")
            for schema in schemas:
                sc = counts(src, schema)
                total = sum(sc.values())
                print(f"  {schema} rows={total} tables={len(sc)}")
            return

        ensure_extensions(dst)
        t0 = time.time()
        for schema in schemas:
            migrate_schema(src, dst, schema, data=data, finish=finish)

        print("\n=== verify counts ===")
        mismatches = []
        for schema in schemas:
            sc = counts(src, schema)
            dc = counts(dst, schema)
            for table, n in sc.items():
                m = dc.get(table, -1)
                mark = "OK" if m == n else "DIFF"
                if m != n:
                    mismatches.append(f"{schema}.{table} src={n} dst={m}")
                print(f"  {mark}\t{schema}.{table}\t{n}\t{m}")
        print(f"done in {time.time() - t0:.1f}s mismatches={len(mismatches)}")
        for line in mismatches:
            print("  MISMATCH", line)


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--yes", action="store_true")
    parser.add_argument(
        "--schemas",
        default=",".join(SCHEMAS),
        help="comma-separated schemas (default: public,metromax_private)",
    )
    parser.add_argument(
        "--finish-only",
        action="store_true",
        help="skip create/copy; only constraints, indexes, sequences",
    )
    args = parser.parse_args()
    schemas = tuple(s.strip() for s in args.schemas.split(",") if s.strip())
    migrate(
        yes=args.yes,
        schemas=schemas,
        data=not args.finish_only,
        finish=True,
    )


if __name__ == "__main__":
    main()

"""Read-only snapshot of public reference tables and whether mm_reference exists. Prints no secrets."""

from online_db import connect

PUBLIC = (
    "metro_lines",
    "stations",
    "line_directions",
    "direction_stops",
    "cell_station",
    "neighbor_station",
    "track_points",
    "map_track_bends",
    "data_version",
    "reference_bundle",
)


def main():
    with connect() as conn, conn.cursor() as cur:
        cur.execute("set transaction isolation level repeatable read, read only")
        cur.execute("show extra_float_digits")
        print("float_digits", cur.fetchone()[0], flush=True)
        cur.execute("""select n.nspname, (select count(*) from pg_tables where schemaname=n.nspname),
                    (select count(*) from pg_proc where pronamespace=n.oid)
                    from pg_namespace n where nspname not like 'pg_%' order by 1""")
        print("schema_counts", cur.fetchall())
        cur.execute("select schemaname,count(*) from pg_tables where schemaname in "
                    "('public','mm_reference','mm_ops') group by 1")
        print("table_counts", dict(cur.fetchall()))
        cur.execute("select table_name,data_type from information_schema.columns "
                    "where table_schema='mm_ops' and column_name='p'")
        print("probabilities", dict(cur.fetchall()))
        cur.execute("select table_schema,count(*) from information_schema.role_table_grants "
                    "where grantee in ('anon','authenticated') and table_schema in "
                    "('mm_reference','mm_ops','public') group by 1")
        print("grant_counts", dict(cur.fetchall()))
        cur.execute("""select distinct n.nspname, c.relname from pg_constraint f
                     join pg_class c on c.oid=f.confrelid join pg_namespace n on n.oid=c.relnamespace
                     where f.connamespace in ('public'::regnamespace,'mm_ops'::regnamespace,'mm_reference'::regnamespace)
                     and n.nspname not in ('public','mm_ops','mm_reference')""")
        print("external_fk", cur.fetchall())
        cur.execute("select extname from pg_extension order by 1")
        print("extensions", [r[0] for r in cur])
        cur.execute("""select distinct grantee from information_schema.role_table_grants
                     where table_schema in ('mm_ops','public','mm_reference')""")
        print("roles", [r[0] for r in cur])
        cur.execute("select current_database(), current_user, version()")
        db, user, version = cur.fetchone()
        print("db", db, "user_ok", bool(user), "pg", version.split(",")[0])
        cur.execute("select pg_database_size(current_database())")
        print("db_bytes", cur.fetchone()[0])
        cur.execute("select nspname from pg_namespace where nspname in ('public','mm_reference','mm_ops') order by 1")
        print("schemas", [r[0] for r in cur.fetchall()])
        cur.execute(
            """select table_name from information_schema.tables
               where table_schema='public' and table_type='BASE TABLE' order by 1"""
        )
        print("public_tables", len(cur.fetchall()))
        for table in PUBLIC:
            cur.execute("select to_regclass(%s)", (f"public.{table}",))
            exists = cur.fetchone()[0]
            if not exists:
                print(table, "MISSING")
                continue
            cur.execute(f"select count(*) from public.{table}")
            print(table, cur.fetchone()[0])
        cur.execute(
            """select dataset, version, min_app_version, size_bytes, checksum_sha256
               from public.data_version order by dataset"""
        )
        for row in cur.fetchall():
            print("data_version", row[0], "version", row[1], "min_app", row[2], "size", row[3], "sha", row[4])
        cur.execute(
            """select dataset, version, min_app_version, octet_length(data), checksum_sha256
               from public.reference_bundle order by dataset, version"""
        )
        for row in cur.fetchall():
            print("bundle", row[0], "version", row[1], "min_app", row[2], "bytes", row[3], "sha", row[4])
        cur.execute(
            """select c.relname, c.relrowsecurity, c.relforcerowsecurity
               from pg_class c join pg_namespace n on n.oid=c.relnamespace
               where n.nspname='public' and c.relkind='r'
                 and c.relname in ('metro_lines','stations','data_version','reference_bundle')
               order by 1"""
        )
        for row in cur.fetchall():
            print("rls", row[0], "on" if row[1] else "off", "force" if row[2] else "noforce")
        cur.execute("select to_regclass('mm_reference.revision'), to_regclass('mm_reference.part'), to_regclass('mm_reference.offline_file')")
        print("mm_reference", cur.fetchone())
        cur.execute(
            """select p.proname from pg_proc p join pg_namespace n on n.oid=p.pronamespace
               where n.nspname='public' and p.proname in ('verified_reference','network_rows_v1','verified_offline_chunk')
               order by 1"""
        )
        print("rpcs", [r[0] for r in cur.fetchall()])
        cur.execute("select rolname from pg_roles where rolname in ('anon','authenticated','service_role') order by 1")
        print("roles", [r[0] for r in cur.fetchall()])
        extra = (
            "signal_station_map",
            "neighbour_signal_station_map",
            "timetable_patterns",
            "timetable_pattern_stops",
            "timetable_trips",
            "line_timings",
            "place",
            "station_facility",
            "station_story",
            "city",
        )
        for table in extra:
            cur.execute("select to_regclass(%s)", (f"public.{table}",))
            if not cur.fetchone()[0]:
                print(table, "MISSING")
                continue
            cur.execute(f"select count(*) from public.{table}")
            print(table, cur.fetchone()[0])
        cur.execute(
            """select grantee, privilege_type from information_schema.role_table_grants
               where table_schema='public' and table_name in ('stations','metro_lines','reference_bundle','data_version')
               order by 1,2"""
        )
        grants = {}
        for grantee, priv in cur.fetchall():
            grants.setdefault(grantee, []).append(priv)
        print("grants", {k: sorted(set(v)) for k, v in grants.items()})


if __name__ == "__main__":
    main()

"""Read-only RLS policies for public reference tables. Prints no secrets."""

from online_db import connect

TABLES = (
    "stations",
    "metro_lines",
    "reference_bundle",
    "data_version",
    "signal_station_map",
    "place",
)


def main():
    with connect() as conn, conn.cursor() as cur:
        cur.execute(
            """select tablename, policyname, cmd, roles, qual
               from pg_policies where schemaname='public' and tablename = any(%s)
               order by tablename, policyname""",
            (list(TABLES),),
        )
        for table, name, cmd, roles, qual in cur.fetchall():
            print(table, name, cmd, roles, (qual or "")[:80])
        cur.execute(
            """select has_table_privilege('anon','public.stations','select'),
                      has_table_privilege('anon','public.stations','insert'),
                      has_table_privilege('anon','public.reference_bundle','select')"""
        )
        print("anon_priv_select_insert_bundle", cur.fetchone())


if __name__ == "__main__":
    main()

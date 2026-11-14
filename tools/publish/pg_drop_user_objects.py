"""Deletes what the owner created in the Supabase database: the schemas metro_reference and metromax_online and the
tables of schema public. Supabase's own schemas (auth, storage, realtime, vault, cron, extensions, graphql*) are NOT
touched: removing them breaks the platform. One transaction: all of it or nothing.

    set SUPABASE_PASSWORD=...
    python tools/publish/pg_drop_user_objects.py            # shows what it will drop, does nothing
    python tools/publish/pg_drop_user_objects.py --yes      # drops
"""
import os
import sys

from pg_inventory import connect

DROP = [
    "DROP SCHEMA IF EXISTS metro_reference CASCADE",
    "DROP SCHEMA IF EXISTS metromax_online CASCADE",
    "DROP TABLE IF EXISTS public.chat_messages, public.chat_rooms, public.feedback, public.products, "
    "public.profiles, public.reviews, public.shops, public.vendors CASCADE",
]


def main():
    if "--yes" not in sys.argv:
        print("would run, in one transaction:")
        for s in DROP:
            print("  ", s)
        print("re-run with --yes to drop")
        return
    with connect() as conn:
        with conn.transaction():
            with conn.cursor() as cur:
                for s in DROP:
                    cur.execute(s)
                    print("ok:", s[:60])
        with conn.cursor() as cur:
            cur.execute("select table_schema, count(*) from information_schema.tables "
                        "where table_schema in ('metro_reference','metromax_online','public') group by 1")
            print("left in the owner's schemas:", cur.fetchall())


if __name__ == "__main__":
    main()

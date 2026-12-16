"""Read-only list of what is on the server: public functions, cron jobs (if any), tables with row counts, views.

    python tools/publish/with_password.py inventory.py
"""
from online_db import connect


def main() -> None:
    with connect() as conn, conn.cursor() as cur:
        cur.execute(
            """select p.proname, pg_get_function_identity_arguments(p.oid) from pg_proc p
               join pg_namespace n on n.oid = p.pronamespace
               where n.nspname = 'public' and not exists (
                   select 1 from pg_depend d where d.objid = p.oid and d.deptype = 'e')
               order by 1"""
        )
        print("== functions")
        for name, args in cur.fetchall():
            print(f"{name}({args})")
        cur.execute(
            "select 1 from information_schema.tables "
            "where table_schema = 'cron' and table_name = 'job'"
        )
        if cur.fetchone():
            cur.execute("select jobid, jobname, schedule, command from cron.job order by jobid")
            print("== cron")
            for row in cur.fetchall():
                print(row)
        else:
            print("== cron (none — not installed on this server)")
        cur.execute(
            """select c.relname, c.relkind, coalesce(s.n_live_tup, 0)
               from pg_class c
               join pg_namespace n on n.oid = c.relnamespace
               left join pg_stat_user_tables s on s.relid = c.oid
               where n.nspname = 'public' and c.relkind in ('r', 'v', 'm')
               order by 1"""
        )
        print("== tables / views")
        for name, kind, rows in cur.fetchall():
            print(f"{kind} {name} {rows}")


if __name__ == "__main__":
    main()

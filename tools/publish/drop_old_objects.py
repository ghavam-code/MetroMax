"""Removes what is left of the first online database (before data design v2, owner's yes of Dec 2026): functions that
point at the schemas metro_reference / metromax_online, which no longer exist, and the two nightly jobs that cleaned
them. Tables are not touched. Without --yes it only lists what it would remove.

    python tools/publish/with_password.py drop_old_objects.py           # lists
    python tools/publish/with_password.py drop_old_objects.py --yes     # removes (one transaction)
"""
import sys

from online_db import connect

JOBS = ["metromax-live-trains-daily", "metromax-chat-daily"]
# Old function names: everything called metromax_* plus the two metro_* ones of the first design.
OLD = """select p.oid::regprocedure::text from pg_proc p join pg_namespace n on n.oid = p.pronamespace
         where n.nspname = 'public' and (p.proname like 'metromax\\_%' or p.proname in ('metro_live_trains', 'metro_reference_snapshot'))
         order by 1"""


def main() -> None:
    with connect() as conn, conn.cursor() as cur:
        cur.execute(OLD)
        functions = [r[0] for r in cur.fetchall()]
        cur.execute("select jobname from cron.job where jobname = any(%s)", (JOBS,))
        jobs = [r[0] for r in cur.fetchall()]
        print(f"{len(functions)} functions:", *functions, sep="\n  ")
        print(f"{len(jobs)} jobs:", *jobs, sep="\n  ")
        if "--yes" not in sys.argv:
            print("nothing was removed; add --yes")
            return
        for f in functions:
            cur.execute(f"drop function {f}")   # regprocedure text is already quoted and schema-qualified
        for j in jobs:
            cur.execute("select cron.unschedule(%s)", (j,))
        conn.commit()
        print("removed")


if __name__ == "__main__":
    main()

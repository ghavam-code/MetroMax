"""Applies only the announcement reader (schema_v2.sql between the announcements marks).

    python tools/publish/with_password.py apply_announcements.py            # print, change nothing
    python tools/publish/with_password.py apply_announcements.py --dry-run  # apply, check, roll back
    python tools/publish/with_password.py apply_announcements.py --yes      # apply, then check
    python tools/publish/with_password.py apply_announcements.py --check    # checks only
"""
import sys
import uuid
from pathlib import Path

from online_db import connect

HERE = Path(__file__).resolve().parent
SCHEMA = (HERE / "schema_v2.sql").read_text(encoding="utf-8")


def slice_sql() -> str:
    start = SCHEMA.index("-- BEGIN announcements")
    end = SCHEMA.index("-- END announcements") + len("-- END announcements")
    return SCHEMA[start:end]


def check(cur) -> list[str]:
    report = []

    def ok(what, passed):
        report.append(("OK   " if passed else "FAIL ") + what)

    def call(sql, *args):
        cur.execute(sql, args)
        return cur.fetchone()[0]

    cur.execute("set local role anon")
    guest = call("select public.app_register(%s, 149, %s)", "announce-device-" + uuid.uuid4().hex[:8], "ir.metromax")
    token = guest["token"]
    cur.execute("reset role")
    cur.execute(
        """insert into public.announcement(title, body, audience, starts_at, ends_at)
           values ('همه', 'پیام برای همه', 'all', now() - interval '1 minute', null),
                  ('احراز', 'فقط احرازشده', 'verified', now() - interval '1 minute', null),
                  ('منقضی', 'نباید دیده شود', 'all', now() - interval '2 days', now() - interval '1 day')
           returning announcement_id"""
    )
    ids = [r[0] for r in cur.fetchall()]
    cur.execute("set local role anon")
    for_guest = call("select public.app_announcements(%s)", token)
    titles = {row["title"] for row in for_guest}
    ok("a guest sees the all-audience message", "همه" in titles)
    ok("a guest does not see a verified-only message", "احراز" not in titles)
    ok("an ended announcement is omitted", "منقضی" not in titles)
    cur.execute("reset role")
    cur.execute("update public.app_user set kyc_level = 1 where user_id = %s", (guest["user_id"],))
    cur.execute("set local role anon")
    for_verified = call("select public.app_announcements(%s)", token)
    ok("a verified account sees both all and verified messages",
       {row["title"] for row in for_verified} >= {"همه", "احراز"})
    ok("ids are stable numbers", all(isinstance(row.get("id"), int) for row in for_verified))
    return report


def main() -> None:
    dry = "--dry-run" in sys.argv
    yes = "--yes" in sys.argv
    check_only = "--check" in sys.argv
    if not dry and not yes and not check_only:
        print(slice_sql())
        print("-- nothing was changed; add --dry-run or --yes")
        return
    with connect() as conn:
        if yes or dry:
            with conn.cursor() as cur:
                cur.execute(slice_sql())
            if not dry:
                conn.commit()
            print("applied (rolled back at the end)" if dry else "applied")
        with conn.cursor() as cur:
            report = check(cur)
        conn.rollback()
    print("\n".join(report))
    if any(line.startswith("FAIL") for line in report):
        sys.exit(1)


if __name__ == "__main__":
    main()

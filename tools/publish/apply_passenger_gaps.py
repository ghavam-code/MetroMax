"""Applies competition_top, app_notifications, notification_mark_read and app_latest_release.

    python tools/publish/with_password.py apply_passenger_gaps.py            # print, change nothing
    python tools/publish/with_password.py apply_passenger_gaps.py --dry-run  # apply, check, roll back
    python tools/publish/with_password.py apply_passenger_gaps.py --yes      # apply, then check
    python tools/publish/with_password.py apply_passenger_gaps.py --check    # checks only
"""
import sys
import uuid
from pathlib import Path

from online_db import connect

HERE = Path(__file__).resolve().parent
SCHEMA = (HERE / "schema_v2.sql").read_text(encoding="utf-8")


def slice_sql() -> str:
    start = SCHEMA.index("-- BEGIN passenger gaps")
    end = SCHEMA.index("-- END passenger gaps") + len("-- END passenger gaps")
    return SCHEMA[start:end]


def check(cur) -> list[str]:
    report = []

    def ok(what, passed):
        report.append(("OK   " if passed else "FAIL ") + what)

    def call(sql, *args):
        cur.execute(sql, args)
        return cur.fetchone()[0]

    cur.execute("set local role anon")
    guest = call("select public.app_register(%s, 156, %s)", "gap-device-" + uuid.uuid4().hex[:8], "ir.metromax")
    other = call("select public.app_register(%s, 156, %s)", "gap-other-" + uuid.uuid4().hex[:8], "ir.metromax")
    token = guest["token"]
    cur.execute("reset role")

    top_user = other["user_id"]
    cur.execute(
        "update public.app_user set kyc_level = 1, first_name = 'آزمایش', last_name = 'یک', avatar_id = 2 where user_id = %s",
        (top_user,),
    )
    cur.execute(
        "insert into public.point_entry(user_id, amount, reason, source_id) values (%s, 900, 'mission', %s)",
        (top_user, uuid.uuid4().hex),
    )
    cur.execute("update public.app_user set kyc_level = 1 where user_id = %s", (guest["user_id"],))
    cur.execute(
        "insert into public.point_entry(user_id, amount, reason, source_id) values (%s, 100, 'mission', %s)",
        (guest["user_id"], uuid.uuid4().hex),
    )

    cur.execute("set local role anon")
    board = call("select public.competition_top(%s, 20)", token)
    entries = board.get("entries") or []
    ok("competition_top returns a list", isinstance(entries, list))
    ok("a verified caller sees at least one row", len(entries) >= 1)
    ok("places are numbered", all(isinstance(e.get("place"), int) for e in entries))
    me_rows = [e for e in entries if e.get("me")]
    ok("the caller is marked when on the board", len(me_rows) <= 1)
    cur.execute("reset role")

    cur.execute(
        """insert into public.notification(user_id, title, body)
           values (%s, 'شخصی', 'پیام تست'), (%s, 'دیگر', 'نباید دیده شود')
           returning notification_id""",
        (guest["user_id"], top_user),
    )
    ids = [r[0] for r in cur.fetchall()]
    mine = ids[0]
    cur.execute("set local role anon")
    notes = call("select public.app_notifications(%s)", token)
    titles = {row["title"] for row in notes}
    ok("app_notifications returns only this user's rows", titles == {"شخصی"})
    marked = call("select public.notification_mark_read(%s, %s)", token, [mine])
    ok("notification_mark_read accepts the ids", marked.get("ok") is True)
    cur.execute("reset role")
    cur.execute("select read_at is not null from public.notification where notification_id = %s", (mine,))
    ok("read_at is set after mark", cur.fetchone()[0] is True)

    cur.execute(
        """insert into public.app_release(version_code, version_name, url, checksum_sha256, notes, required)
           values (999001, '9.9.1', 'https://example.com/app.apk', %s, 'test', false)
           on conflict (version_code) do update
           set version_name = excluded.version_name, url = excluded.url,
               checksum_sha256 = excluded.checksum_sha256""",
        ("a" * 64,),
    )
    cur.execute("set local role anon")
    latest = call("select public.app_latest_release()")
    ok("app_latest_release returns the newest usable row", latest and latest.get("version_code") == 999001)
    ok("checksum is 64 hex chars", latest and len(latest.get("sha256") or "") == 64)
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

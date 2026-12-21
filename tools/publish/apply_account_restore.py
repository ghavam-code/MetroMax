"""Applies only the account-restore functions (schema_v2.sql, between the account-restore marks)
and lets the live submit_points pay a mission whose progress row already exists.

    python tools/publish/with_password.py apply_account_restore.py            # print, change nothing
    python tools/publish/with_password.py apply_account_restore.py --dry-run  # apply, check, roll back
    python tools/publish/with_password.py apply_account_restore.py --yes      # apply, then check
    python tools/publish/with_password.py apply_account_restore.py --check    # checks only
"""
import json
import sys
import uuid
from pathlib import Path

from online_db import connect

HERE = Path(__file__).resolve().parent
SCHEMA = (HERE / "schema_v2.sql").read_text(encoding="utf-8")

OLD_PAY = """insert into public.user_mission(user_id, mission_id, period_key, progress, claimed_at)
                    values (me.user_id, m.mission_id, v_period, m.target, v_at) on conflict do nothing;
                if found then
                    insert into public.point_entry(user_id, amount, reason, source_id)
                        values (me.user_id, m.points, 'mission', 'mission:' || m.mission_id || ':' || v_period) on conflict do nothing;
                end if;"""

NEW_PAY = """insert into public.user_mission(user_id, mission_id, period_key, progress, claimed_at)
                    values (me.user_id, m.mission_id, v_period, m.target, v_at)
                    on conflict (user_id, mission_id, period_key) do update
                       set progress = greatest(public.user_mission.progress, excluded.progress),
                           claimed_at = coalesce(public.user_mission.claimed_at, excluded.claimed_at);
                insert into public.point_entry(user_id, amount, reason, source_id)
                    values (me.user_id, m.points, 'mission', 'mission:' || m.mission_id || ':' || v_period) on conflict do nothing;"""


def restore_sql() -> str:
    start = SCHEMA.index("-- BEGIN account restore")
    end = SCHEMA.index("-- END account restore") + len("-- END account restore")
    return SCHEMA[start:end]


def patched_submit(cur) -> str:
    cur.execute("""select pg_get_functiondef(p.oid) from pg_proc p
                   join pg_namespace n on n.oid = p.pronamespace
                   where n.nspname = 'public' and p.proname = 'submit_points'""")
    body = cur.fetchone()[0]
    if NEW_PAY.strip() in body:
        return ""
    if OLD_PAY not in body:
        raise SystemExit("live submit_points no longer has the mission payment this patch expects")
    return body.replace(OLD_PAY, NEW_PAY, 1)


def check(cur) -> list[str]:
    report = []

    def ok(what, passed):
        report.append(("OK   " if passed else "FAIL ") + what)

    def call(sql, *args):
        cur.execute(sql, args)
        return cur.fetchone()[0]

    cur.execute("set local role anon")
    guest = call("select public.app_register(%s, 149, %s)", "restore-device-" + uuid.uuid4().hex[:8], "ir.metromax")
    token = guest["token"]
    saved = call("select public.save_profile(%s, %s, %s, %s)", token, "  سارا  ", "محمدی", 2)
    ok("a name and avatar are saved", saved.get("ok") is True)
    ok("an empty name is refused", call("select public.save_profile(%s, %s, %s, %s)", token, "  ", "x", 1).get("reason") == "bad_name")
    ok("an avatar outside the list is refused", call("select public.save_profile(%s, %s, %s, %s)", token, "سارا", "", 101).get("reason") == "bad_avatar")
    back = call("select public.app_restore(%s)", token)
    ok("restore returns the saved name and avatar", back.get("first_name") == "سارا" and back.get("last_name") == "محمدی" and back.get("avatar_id") == 2)
    ok("restore has no ride list", "rides" not in back and "visits" not in back and isinstance(back.get("stations"), list))
    cur.execute("select to_char((now() at time zone 'Asia/Tehran')::date, 'YYYY-MM-DD'), now()")
    day, now = cur.fetchone()
    stamp = now.isoformat()
    progress = call(
        "select public.save_mission_progress(%s, %s::jsonb)",
        token,
        json.dumps([{"mission_id": "chat_daily", "period_key": day, "progress": 2, "claimed": False}]),
    )
    ok("mission progress is kept", progress.get("ok") is True)
    again = call("select public.app_restore(%s)", token)
    row = next((m for m in again.get("missions") or [] if m.get("mission_id") == "chat_daily"), None)
    ok("restore returns the unfinished mission", row is not None and row.get("progress") == 2 and row.get("claimed") is False)
    before = call("select public.app_me(%s)", token)["points"]
    claim = call(
        "select public.submit_points(%s, %s::jsonb)",
        token,
        json.dumps([{"id": str(uuid.uuid4()), "kind": "mission", "mission_id": "chat_daily", "at": stamp}]),
    )
    ok("a guest still earns no mission points", bool(claim.get("refused")) and call("select public.app_me(%s)", token)["points"] == before)
    cur.execute("reset role")
    cur.execute("update public.app_user set kyc_level = 1 where user_id = %s", (guest["user_id"],))
    cur.execute(
        """insert into public.subscription(user_id, source, starts_at, ends_at)
           values (%s, 'purchase', now(), now() + interval '2 days')""",
        (guest["user_id"],),
    )
    cur.execute("set local role anon")
    paid = call(
        "select public.submit_points(%s, %s::jsonb)",
        token,
        json.dumps([{"id": str(uuid.uuid4()), "kind": "mission", "mission_id": "chat_daily", "at": stamp}]),
    )
    after = call("select public.app_me(%s)", token)["points"]
    ok("a claim still pays after progress was saved", len(paid.get("accepted") or []) == 1 and after == before + 10)
    call(
        "select public.submit_points(%s, %s::jsonb)",
        token,
        json.dumps([{"id": str(uuid.uuid4()), "kind": "mission", "mission_id": "chat_daily", "at": stamp}]),
    )
    ok("the same mission is not paid twice", call("select public.app_me(%s)", token)["points"] == after)
    restored = call("select public.app_restore(%s)", token)
    ok("restore counts the mission points", restored.get("mission_points") == 10)
    return report


def main() -> None:
    dry = "--dry-run" in sys.argv
    yes = "--yes" in sys.argv
    check_only = "--check" in sys.argv
    if not dry and not yes and not check_only:
        print(restore_sql())
        print("-- also patches live submit_points so saved progress does not block the mission payment")
        print("-- nothing was changed; add --dry-run or --yes")
        return
    with connect() as conn:
        if yes or dry:
            with conn.cursor() as cur:
                cur.execute(restore_sql())
                changed = patched_submit(cur)
                if changed:
                    cur.execute(changed)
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

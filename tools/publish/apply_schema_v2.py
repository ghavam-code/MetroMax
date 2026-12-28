"""Applies design v2 of the online database (tools/publish/schema_v2.sql, additive only) and its reference rows, in one
transaction, then checks every app function inside a transaction that is rolled back (nothing is left behind).

    python tools/publish/with_password.py apply_schema_v2.py            # prints what would run, changes nothing
    python tools/publish/with_password.py apply_schema_v2.py --yes      # applies, then runs the checks
    python tools/publish/with_password.py apply_schema_v2.py --check    # the checks only
    python tools/publish/with_password.py apply_schema_v2.py --dry-run  # applies, checks, rolls everything back

The seed takes only known values: the settings agreed with the owner, the limits, the point rules and the 100 ranks
(read from the app's Ranks.kt, so the two never differ). No price is invented: the plans stay empty until the owner sets them.
"""
import datetime as dt
import json
import re
import sys
import uuid
from pathlib import Path

from psycopg import sql

from online_db import connect
from schema_v2_names import COLUMNS, TABLES

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[1]
RANKS = REPO / "android/app/src/main/java/ir/metromax/profile/Ranks.kt"

SETTINGS = [
    (1, "min_version_Mandatory", "کف نسخه برای اجرای برنامه", None, "001001109"),
    (5, "maintenance", "حالت تعمیرات (۰ یا ۱) و متن پیام آن", 0, ""),
    (6, "points_per_pro_day", "امتیاز لازم برای یک روز اشتراک", 1000, None),
    (7, "invite_reward_days", "روز اشتراک هدیهٔ دعوت برای هر دو طرف", 7, None),
    (8, "invite_reward_points", "امتیاز هدیهٔ دعوت برای هر دو طرف", 500, None),
    (9, "daily_trip_points_max", "سقف امتیاز سفر در روز", 1500, None),
    (10, "chat_message_gap_sec", "فاصلهٔ کمینهٔ دو پیام یک نفر (ثانیه)", 10, None),
    (11, "chat_hide_reports", "تعداد گزارش از افراد مختلف برای پنهان شدن پیام", 3, None),
    (12, "entitlement_recheck_days", "پس از چند روز آفلاین، اشتراک دوباره بررسی شود", 30, None),
    (13, "shops_online", "فروشگاه‌ها از سرور خوانده شوند (۰ = نمونهٔ روی گوشی)", 0, None),
    (14, "chat_online", "گفتگو از سرور باشد (۰ = نمونهٔ روی گوشی)", 1, None),
    (15, "quiz_points_each", "بیشترین امتیاز یک جواب درست مسابقهٔ قطار", 4, None),
    (16, "daily_quiz_points_max", "سقف امتیاز مسابقهٔ قطار در روز", 200, None),
    (17, "welcome_pro_days", "تنظیم قدیمی هدیهٔ نصب، بدون استفاده", 30, None),
    (18, "kyc_attempts_per_day", "دفعات استعلام شاهکار هر نفر در ۲۴ ساعت", 3, None),
    (19, "kyc_calls_per_day_max", "سقف کل استعلام‌های شاهکار در ۲۴ ساعت (هزینه دارد)", 200, None),
    (20, "welcome_pro_days_admin", "تنظیم قدیمی هدیهٔ نصب مدیریت، بدون استفاده", 180, None),
    (21, "Skipping_pro_and_enable_pro_for_all", "دورهٔ رایگان: همه به بخش‌های اشتراکی دسترسی دارند (احراز همچنان خرید می‌خواهد) و روزهای اشتراک‌ها کم نمی‌شود (۰ یا ۱)", 1, None),
    (22, "min_version_Optional", "کف نسخه برای یادآوری روزانه", None, "001001109"),
    (23, "Send_100_Recently_BugApp_to_Server", "ارسال صد خطای اخیر برنامه", 1, None),
    (25, "local_companions_count", "تعداد همراه‌های محلی", 2, None),
    (24, "firebase_reports", "ارسال گزارش خرابی و عملکرد به Firebase (۰ یا ۱)", 1, None),
]
TOMAN = 10   # rials
LIMITS = [  # (user type, operation, daily max in rials; None = no limit)
    ("normal", "withdraw", 100_000 * TOMAN), ("normal", "transfer", 20_000_000 * TOMAN), ("normal", "purchase", 20_000_000 * TOMAN),
    ("vendor", "withdraw", None), ("vendor", "transfer", 20_000_000 * TOMAN), ("vendor", "purchase", 20_000_000 * TOMAN),
    ("shop", "withdraw", None), ("shop", "transfer", 20_000_000 * TOMAN), ("shop", "purchase", 20_000_000 * TOMAN),
]
POINT_RULES = [("station", 10, "هر ایستگاه طی‌شده"), ("new_station", 30, "هر ایستگاهی که بار اول رفته شده"),
               ("trip", 20, "هر سفر با دو ایستگاه یا بیشتر"), ("line", 300, "کامل شدن همهٔ ایستگاه‌های یک خط (مدال)"),
               ("review", 15, "نظر دربارهٔ فروشنده پس از خرید"), ("shop", 100, "فروشگاه خود که تأیید شده")]
ROLES = [("owner", "مدیر کل"), ("support", "پشتیبانی"), ("finance", "مالی"), ("content", "محتوا"), ("survey", "جمع‌آوری داده")]


def ranks() -> list[tuple[int, str, int]]:
    """The 100 ranks exactly as the app computes them (Ranks.kt): titles, TOP and CURVE are read from the source."""
    text = RANKS.read_text(encoding="utf-8")
    top = int(re.search(r"const val TOP = ([\d_]+)", text).group(1).replace("_", ""))
    curve = float(re.search(r"const val CURVE = ([\d.]+)", text).group(1))
    block = text[text.index("private val titles = listOf("):text.index("val all: List<Rank>")]
    titles = re.findall(r'"([^"]+)"', block)
    assert len(titles) == 100, len(titles)
    return [(i + 1, t, int(top * (i / 99) ** curve / 10 + 0.5) * 10) for i, t in enumerate(titles)]


def seed(cur) -> None:
    for row in SETTINGS:
        cur.execute("""insert into public.base_setting(setting_id, name, description, int_value, text_value) values (%s, %s, %s, %s, %s)
                       on conflict (setting_id) do nothing""", row)
    cur.execute("""insert into public.base_setting(setting_id, name, description, int_value, text_value)
                   select coalesce((select max(setting_id) from public.base_setting), 0) + 1,
                          'firebase_reports', 'ارسال گزارش خرابی و عملکرد به Firebase (۰ یا ۱)', 1, null
                   where not exists (select 1 from public.base_setting where name = 'firebase_reports')""")
    for user_type, op, limit in LIMITS:
        cur.execute("""insert into public.limit_rule(user_type, operation, daily_max_rial)
                       select %s, %s, %s where not exists (select 1 from public.limit_rule where user_type = %s and operation = %s and user_id is null)""",
                    (user_type, op, limit, user_type, op))
    for key, points, text in POINT_RULES:
        cur.execute("insert into public.point_rule(rule_key, points, description) values (%s, %s, %s) on conflict do nothing", (key, points, text))
    for level, title, minimum in ranks():
        cur.execute("insert into public.rank_def(level, title, min_points) values (%s, %s, %s) on conflict do nothing", (level, title, minimum))
    for role, title in ROLES:
        cur.execute("insert into public.admin_role(role_id, title) values (%s, %s) on conflict do nothing", (role, title))
    # Every night at 03:30 Tehran (00:00 UTC): the registration log is pruned (guests themselves are never removed).
    cur.execute("select cron.schedule('remove-idle-guests', '0 0 * * *', 'select public.remove_idle_guests()')")
    for dataset in ("network", "timetable", "cells", "content", "settings"):
        cur.execute("insert into public.data_version(dataset, version) values (%s, 1) on conflict do nothing", (dataset,))
    # Every night at 00:05 Tehran (20:35 UTC): while the free period is on, the subscriptions do not run down.
    cur.execute("select cron.schedule('pro-for-all-tick', '35 20 * * *', 'select public.pro_for_all_tick()')")
    # The metro data the app ships: nothing is newer until the owner publishes a bundle.
    shipped = json.loads((REPO / "android/app/src/main/assets/database/metro.meta.json").read_text(encoding="utf-8"))["data_version"]
    cur.execute("update public.data_version set version = %s where dataset = 'network' and version < %s", (shipped, shipped))


def describe(cur) -> list[str]:
    """Gives every v2 table and column its Persian description (the data viewer shows them); returns what has none."""
    missing = []
    for table, text in TABLES.items():
        cur.execute(sql.SQL("comment on table public.{} is {}").format(sql.Identifier(table), sql.Literal(text)))
        cur.execute("select column_name from information_schema.columns where table_schema = 'public' and table_name = %s", (table,))
        for (column,) in cur.fetchall():
            if column in COLUMNS:
                cur.execute(sql.SQL("comment on column public.{}.{} is {}").format(sql.Identifier(table), sql.Identifier(column), sql.Literal(COLUMNS[column])))
            else:
                missing.append(f"{table}.{column}")
    return missing


def check(cur) -> list[str]:
    """Every app function, as the anonymous app would call it; all inside the caller's transaction, rolled back after."""
    report = []

    def ok(name: str, condition: bool) -> None:
        report.append(("PASS " if condition else "FAIL ") + name)

    def call(sql: str, *args):
        cur.execute(sql, args)
        return cur.fetchone()[0]

    cur.execute("set local role anon")
    a = call("select public.app_register(%s, 94)", "test-device-aaaa")
    b = call("select public.app_register(%s, 94)", "test-device-bbbb")
    ok("register gives a token", len(a["token"]) == 64)
    ok("a guest has no identity gift", call("select public.app_me(%s)", a["token"])["pro_until"] is None)
    # Installing again on the same phone rejoins its guest; the old token stops working.
    again = call("select public.app_register(%s, 95, 'ir.metromax')", "test-device-aaaa")
    try:
        cur.execute("savepoint s")
        call("select public.app_me(%s)", a["token"])
        old_token_works = True
    except Exception:
        cur.execute("rollback to savepoint s")
        old_token_works = False
    ok("a reinstall on the same phone rejoins the same guest and ends the old token",
       again["user_id"] == a["user_id"] and again["rejoined"] is True and not old_token_works)
    a = again
    # The admin edition on the same phone (same device id) keeps a guest of its own.
    same_phone = call("select public.app_register(%s, 95, 'ir.metromax.admin')", "test-device-aaaa")
    ok("the other edition on the same phone has its own guest", same_phone["user_id"] != a["user_id"])
    cur.execute("reset role")
    ok("neither edition grants Pro by device", call(
        "select count(*) from public.subscription where source='welcome' and user_id=any(%s)",
        [a["user_id"], same_phone["user_id"]]) == 0)
    cur.execute("savepoint identity_gift")
    cur.execute("update public.app_user set kyc_level=1,national_code_hash=extensions.gen_random_bytes(32) where user_id=%s", (a["user_id"],))
    for _ in range(2):
        cur.execute("select public.grant_welcome(%s)", (a["user_id"],))
    ok("one 30-day gift per verified identity", call(
        "select count(*)=1 and bool_and(ends_at=starts_at+interval '30 days') from public.subscription where source='welcome' and user_id=%s",
        a["user_id"]))
    cur.execute("rollback to savepoint identity_gift")
    # Keep a running subscription for the independent freeze checks.
    cur.execute("insert into public.subscription(user_id,source,starts_at,ends_at) values (%s,'admin_gift',now(),now()+interval '1 day')", (a["user_id"],))
    # The free period: Pro for everyone, the subscriptions held still.
    cur.execute("update public.base_setting set int_value = 0 where name = 'Skipping_pro_and_enable_pro_for_all'")
    lone = call("select public.app_register(%s, 97)", "test-device-free")
    cur.execute("delete from public.subscription where user_id = %s", (lone["user_id"],))
    off = call("select public.is_pro(%s)", lone["user_id"])
    cur.execute("update public.base_setting set int_value = 1 where name = 'Skipping_pro_and_enable_pro_for_all'")
    ok("a guest has Pro only during the promotion", off is False and call("select public.is_pro(%s)", lone["user_id"]) is True)
    # Exercise changes as an operator would store them; restore the policy before the other RPC checks.
    cur.execute("savepoint game_policy")
    cur.execute("""do $matrix$
        declare required integer; actual integer; enabled integer; skipping integer; plan_kind text;
            subject bigint := (select user_id from public.app_user where device_id = 'test-device-free' order by user_id desc limit 1);
            expected boolean;
        begin
            update public.all_section_isactive_subscription_account
                set is_active = true, subscription = 'free', account = 'NotVerify'
                where section_key in ('ChatGame','GamesView');
            foreach plan_kind in array array['free', 'pro'] loop
                update public.all_section_isactive_subscription_account
                    set subscription = plan_kind where section_key = 'Game';
                for required in 0..3 loop
                    update public.all_section_isactive_subscription_account
                        set account = case when required = 0 then 'NotVerify' else 'Verify_' || required end
                        where section_key = 'Game';
                    for actual in 0..3 loop
                        update public.app_user set kyc_level = actual where user_id = subject;
                        for enabled in 0..1 loop
                            update public.all_section_isactive_subscription_account
                                set is_active = (enabled = 1) where section_key = 'Game';
                            for skipping in 0..1 loop
                                update public.base_setting set int_value = skipping where name = 'Skipping_pro_and_enable_pro_for_all';
                                expected := enabled = 1 and actual >= required and (plan_kind = 'free' or
                                    skipping = 1);
                                if public.feature_allowed(subject, 'Game') is distinct from expected then
                                    raise exception 'Unexpected Game policy: %, %, %, %, %', plan_kind, required, actual, enabled, skipping;
                                end if;
                            end loop;
                        end loop;
                    end loop;
                end loop;
            end loop;
        end $matrix$""")
    # A disabled parent still denies Game even if another switch looks open.
    cur.execute("""update public.all_section_isactive_subscription_account
                   set is_active=false where section_key='GamesView'""")
    ok("a disabled parent overrides Game", not call("select public.feature_allowed(%s,'Game')", lone["user_id"]))
    ok("a missing policy denies access", not call("select public.feature_allowed(%s,'MissingPolicy')", lone["user_id"]))
    cur.execute("""update public.all_section_isactive_subscription_account
                   set is_active=true, subscription='free', account='NotVerify' where section_key='Trip'""")
    ok("Trip follows the policy table", call("select public.feature_allowed(%s,'Trip')", lone["user_id"]))
    cur.execute("rollback to savepoint game_policy")
    ok("all 128 combinations of Game activity, subscription, promotion and verification", True)
    cur.execute("delete from public.pro_freeze_day where day = (now() at time zone 'Asia/Tehran')::date")
    cur.execute("select ends_at from public.subscription where source = 'admin_gift' and user_id = %s", (a["user_id"],))
    before_end = cur.fetchone()[0]
    first_tick = call("select public.pro_for_all_tick()")
    second_tick = call("select public.pro_for_all_tick()")
    cur.execute("select ends_at - %s from public.subscription where source = 'admin_gift' and user_id = %s", (before_end, a["user_id"]))
    ok("in the free period a subscription ends a day later, once a day", first_tick > 0 and second_tick == 0
       and cur.fetchone()[0] == dt.timedelta(days=1))
    cur.execute("update public.base_setting set int_value = 0 where name = 'Skipping_pro_and_enable_pro_for_all'")
    ok("without the free period nothing moves", call("select public.pro_for_all_tick()") == 0)
    cur.execute("update public.app_user set last_seen_at = now() - interval '90 days' where user_id = %s", (lone["user_id"],))
    call("select public.remove_idle_guests()")
    cur.execute("select count(*) from public.app_user where user_id = %s", (lone["user_id"],))
    ok("a guest is never removed, however long idle (its phone keeps its welcome used)", cur.fetchone()[0] == 1)
    cur.execute("set local role anon")
    cur.execute("set local role anon")
    me = call("select public.app_me(%s)", a["token"])
    ok("a guest is kyc 0 and out of the competition", me["kyc_level"] == 0 and me["in_competition"] is False)
    for table in ("app_user", "wallet", "ride", "point_entry", "signal_station_map"):
        try:
            cur.execute("savepoint s")
            cur.execute(f"select count(*) from public.{table}")
            ok(f"anon cannot read {table}", False)
        except Exception:
            cur.execute("rollback to savepoint s")
            ok(f"anon cannot read {table}", True)
    ok("anon reads the settings", call("select count(*) from public.base_setting") >= 11)
    try:
        cur.execute("savepoint s")
        call("select public.app_me(%s)", "0" * 64)
        ok("a wrong token is refused", False)
    except Exception as e:
        cur.execute("rollback to savepoint s")
        ok("a wrong token is refused", "session_ended" in str(e))

    cur.execute("select station_id from public.stations order by station_id limit 3")
    s1, s2, s3 = [r[0] for r in cur.fetchall()]
    def when(minutes_ago: float) -> str:
        return (dt.datetime.now(dt.timezone.utc) - dt.timedelta(minutes=minutes_ago)).isoformat()

    def a_ride(start_ago: float, gap_min: float, stations=None) -> dict:
        stations = stations or (s1, s2, s3)
        return {"id": str(uuid.uuid4()), "started_at": when(start_ago), "origin": stations[0], "destination": stations[-1], "reached": True,
                "visits": [{"station_id": s, "t": when(start_ago - i * gap_min)} for i, s in enumerate(stations)]}

    ride = a_ride(120, 10)
    res = call("select public.submit_rides(%s, %s::jsonb)", a["token"], json.dumps([ride]))
    again = call("select public.submit_rides(%s, %s::jsonb)", a["token"], json.dumps([ride]))
    ok("a ride is taken, and the same ride twice only once", res["accepted"] == [ride["id"]] and again["accepted"] == [ride["id"]])
    points = call("select public.app_me(%s)", a["token"])["points"]
    cur.execute("reset role")
    cur.execute("select array_agg(line_id) from public.user_medal where user_id = %s", (a["user_id"],))
    medals = cur.fetchone()[0] or []
    cur.execute("set local role anon")
    # Stations 1-3 are the whole Hashtgerd line: its medal comes too.
    ok(f"points: 3 stations, 3 new, 1 trip, medals {medals} = {points}", points == 3 * 10 + 3 * 30 + 20 + 300 * len(medals))
    ok("the three-station line is conquered", "tehran-5g" in medals)
    me = call("select public.app_me(%s)", a["token"])
    ok("app_me gives the medals, rides and rank", "tehran-5g" in me["medals"] and me["rides"] == 1 and me["rank"] >= 1)

    # Odd rides are kept with their doubt (owner: they show the app's faults); only what cannot be stored is refused.
    bad = dict(ride, id=str(uuid.uuid4()), visits=list(reversed(ride["visits"])))
    old = a_ride(60 * 24 * 50, 10)
    fast = a_ride(100, 0.2)
    broken = {"id": "not-a-uuid", "visits": "nonsense"}
    nowhere = dict(a_ride(90, 5), id=str(uuid.uuid4()))
    nowhere["visits"][1]["station_id"] = 987654
    res = call("select public.submit_rides(%s, %s::jsonb)", a["token"], json.dumps([broken, bad, old, fast, nowhere]))
    ok("v2 refusals mirror deterministic rejects only", res.get("version") == 2 and res["retry"] == []
       and [item["id"] for item in res["rejected"]] == res["refused"])
    ok("out of order, 50 days old and too fast rides are kept; malformed and unknown-station ones refused, the batch goes on",
       set(res["accepted"]) == {bad["id"], old["id"], fast["id"]} and set(res["refused"]) == {"not-a-uuid", nowhere["id"]})
    cur.execute("reset role")
    cur.execute("select ride_id::text, status, doubt from public.ride where ride_id::text = any(%s)", ([bad["id"], old["id"], fast["id"]],))
    doubts = {r[0]: (r[1], r[2]) for r in cur.fetchall()}
    cur.execute("set local role anon")
    ok("each odd ride is marked with its reason (in Persian)",
       all(s == "suspicious" and d for s, d in doubts.values()) and "ترتیب" in doubts[bad["id"]][1]
       and "۴۵ روز" in doubts[old["id"]][1] and "۱۵۰" in doubts[fast["id"]][1])
    me = call("select public.app_me(%s)", a["token"])
    ok("odd rides earn nothing until reviewed, and the app is told how many wait", me["points"] == points and me["rides_in_review"] == 3)
    for fn in ("select public.rides_in_review()", "select public.ride_decide(%s::uuid, true)"):
        try:
            cur.execute("savepoint s")
            cur.execute(fn, (fast["id"],) if "%s" in fn else None)
            ok(f"the app cannot call {fn.split('.')[1].split('(')[0]}", False)
        except Exception:
            cur.execute("rollback to savepoint s")
            ok(f"the app cannot call {fn.split('.')[1].split('(')[0]}", True)
    # An administrator signed in through Supabase Auth: the first one in administrators.
    cur.execute("reset role")
    cur.execute("select user_id::text from public.administrators limit 1")
    admin_uid = cur.fetchone()[0]
    cur.execute("set local role authenticated")
    cur.execute("select set_config('request.jwt.claims', %s, true)", (json.dumps({"sub": admin_uid, "role": "authenticated"}),))
    waiting = call("select public.rides_in_review()")
    ok("the admin sees the three waiting rides with their stations", {w["ride_id"] for w in waiting} >= {bad["id"], old["id"], fast["id"]}
       and all(w["stations"] for w in waiting))
    ok("the admin approves one", call("select public.ride_decide(%s::uuid, true, 'test')", fast["id"])["ok"] is True)
    ok("and rejects another", call("select public.ride_decide(%s::uuid, false, 'test')", bad["id"])["ok"] is True)
    ok("a ride is decided only once", call("select public.ride_decide(%s::uuid, true)", bad["id"])["reason"] == "not_waiting")
    cur.execute("reset role")
    cur.execute("set local role anon")
    me = call("select public.app_me(%s)", a["token"])
    ok(f"the approved ride earns its points now (3 stations + trip: {me['points']} = {points} + 50), the rejected one nothing",
       me["points"] == points + 50 and me["rides_in_review"] == 1)
    invite = call("select public.redeem_invite(%s, %s)", b["token"], "NOPE")
    ok("an unverified user cannot use an invite", invite["reason"] == "not_verified")
    wallet = call("select public.wallet_balance(%s)", a["token"])
    ok("an unverified user has no wallet", wallet["reason"] == "not_verified")

    # Two verified users, as the provider will make them one day (only the owner's connection may set this).
    cur.execute("reset role")
    cur.execute("update public.app_user set kyc_level = 1, invite_code = 'TESTA1' where user_id = %s", (a["user_id"],))
    cur.execute("update public.app_user set kyc_level = 1 where user_id in (%s, %s)", (b["user_id"], same_phone["user_id"]))
    cur.execute("""update public.all_section_isactive_subscription_account
                   set is_active = true where section_key = 'WalletPay'""")
    cur.execute("set local role anon")
    fresh = call("select public.app_register(%s, 95)", "test-device-aaaa")
    ok("a verified account is never rejoined by the phone (a new guest instead)", fresh["user_id"] != a["user_id"])
    ok("an invite from the same phone is refused", call("select public.redeem_invite(%s, 'TESTA1')", same_phone["token"])["reason"] == "same_phone")
    ok("an invite from another phone is taken", call("select public.redeem_invite(%s, 'TESTA1')", b["token"])["ok"] is True)
    ok("an invite twice is refused", call("select public.redeem_invite(%s, 'TESTA1')", b["token"])["reason"] == "already_used")
    pro = call("select public.app_me(%s)", b["token"])
    ok("the invite gives both sides Pro and 500 points", pro["pro_until"] is not None and pro["points"] == 500)

    wa = call("select public.wallet_balance(%s)", a["token"])
    wb = call("select public.wallet_balance(%s)", b["token"])
    cur.execute("reset role")
    cur.execute("update public.wallet set balance_rial = 5000000 where wallet_code = %s", (wa["wallet_code"],))
    cur.execute("set local role anon")
    sent = call("select public.wallet_send(%s, %s, 1000000, 'request-0001', 'transfer')", a["token"], wb["wallet_code"])
    repeat = call("select public.wallet_send(%s, %s, 1000000, 'request-0001', 'transfer')", a["token"], wb["wallet_code"])
    ok("a transfer goes through once for one request key", sent["ok"] is True and repeat.get("repeat") is True)
    ok("balances moved", call("select public.wallet_balance(%s)", b["token"])["balance_rial"] == 1000000
       and call("select public.wallet_balance(%s)", a["token"])["balance_rial"] == 4000000)
    ok("more than the balance is refused",
       call("select public.wallet_send(%s, %s, 9000000, 'request-0002', 'transfer')", a["token"], wb["wallet_code"])["reason"] == "not_enough")
    ok("buying from a non-seller is refused",
       call("select public.wallet_send(%s, %s, 1000, 'request-0003', 'purchase')", a["token"], wb["wallet_code"])["reason"] == "not_a_seller")
    cur.execute("reset role")
    cur.execute("select coalesce(sum(amount_rial), 0) from public.ledger_entry")
    ok("the ledger adds up to zero", cur.fetchone()[0] == 0)

    # Chat: Pro and verified (both got Pro from the invite), the gap between two messages, banned words, three reports hide.
    cur.execute("insert into public.banned_word(word) values ('واژه‌بد') on conflict do nothing")
    cur.execute("set local role anon")
    room = json.dumps({"room_id": "test-room-1", "kind": "station", "city_id": "tehran", "station_id": s1})
    c = call("select public.app_register(%s, 94)", "test-device-cccc")
    ok("a guest cannot chat", call("select public.chat_send(%s, %s::jsonb, 'x', 'سلام')", c["token"], room)["reason"] == "not_allowed")
    first = call("select public.chat_send(%s, %s::jsonb, 'مسافر', 'سلام')", b["token"], room)
    ok("a verified Pro user writes", first["ok"] is True)
    ok("a second message too soon is refused", call("select public.chat_send(%s, %s::jsonb, 'مسافر', 'دوباره')", b["token"], room)["reason"] == "too_soon")
    ok("a banned word is refused", call("select public.chat_send(%s, %s::jsonb, 'الف', 'این واژه‌بد است')", a["token"], room)["reason"] == "banned_word")
    seen = call("select public.chat_messages(%s, 'test-room-1', 0)", a["token"])
    ok("others read the message, not as theirs", len(seen) == 1 and seen[0]["mine"] is False and seen[0]["body"] == "سلام")
    ok("a guest reads the room", len(call("select public.chat_messages(%s, 'test-room-1', 0)", c["token"])) == 1)
    ok("a guest's report does not count",
       call("select public.chat_report_message(%s, %s, 'test')", c["token"], first["message_id"])["reason"] == "not_allowed")
    cur.execute("reset role")
    cur.execute("update public.app_user set kyc_level = 1 where user_id = %s", (c["user_id"],))
    for who in (c, same_phone):   # same_phone's invite was refused: no Pro yet
        cur.execute("insert into public.subscription(user_id, source, starts_at, ends_at) values (%s, 'admin_gift', now(), now() + interval '1 day')",
                    (who["user_id"],))
    cur.execute("set local role anon")
    for who in (a, same_phone, c):
        call("select public.chat_report_message(%s, %s, 'test')", who["token"], first["message_id"])
    ok("three reports from people who may chat hide the message", call("select public.chat_messages(%s, 'test-room-1', 0)", a["token"]) == [])

    # Sellers: a shop needs verification 3, waits for an admin, then is seen; reviews only after paying it, once.
    ok("a shop needs verification 3", call("select public.seller_register(%s, 'shop', 'دکهٔ آزمایشی', '', %s::jsonb)",
                                           a["token"], json.dumps({"station_id": s1}))["reason"] == "not_verified")
    cur.execute("reset role")
    cur.execute("update public.app_user set kyc_level = 3 where user_id = %s", (a["user_id"],))
    cur.execute("set local role anon")
    shop = call("select public.seller_register(%s, 'shop', 'دکهٔ آزمایشی', '', %s::jsonb)", a["token"], json.dumps({"station_id": s1}))
    ok("a shop waits for an admin and is not shown meanwhile", shop["status"] == "pending"
       and all(x["seller_id"] != shop["seller_id"] for x in call("select public.seller_public(%s)", s1)))
    try:
        cur.execute("savepoint s")
        call("select public.seller_decide(%s, true, '')", shop["seller_id"])
        ok("the app cannot approve a shop", False)
    except Exception:
        cur.execute("rollback to savepoint s")
        ok("the app cannot approve a shop", True)
    cur.execute("reset role")
    cur.execute("update public.seller set status = 'approved' where seller_id = %s", (shop["seller_id"],))
    cur.execute("set local role anon")
    shown = [x for x in call("select public.seller_public(%s)", s1) if x["seller_id"] == shop["seller_id"]]
    ok("an approved shop is shown with the code to pay it", len(shown) == 1 and shown[0]["wallet_code"] == wa["wallet_code"])
    ok("only the owner keeps products", call("select public.product_save(%s, %s, %s::jsonb)", b["token"], shop["seller_id"],
                                              json.dumps({"name": "چای", "price_rial": 50000}))["reason"] == "not_owner")
    tea = call("select public.product_save(%s, %s, %s::jsonb)", a["token"], shop["seller_id"], json.dumps({"name": "چای", "price_rial": 50000}))
    ok("another seller's product cannot be changed", call("select public.product_save(%s, %s, %s::jsonb)", a["token"], shop["seller_id"],
       json.dumps({"product_id": tea["product_id"] + 100000, "name": "x", "price_rial": 1}))["reason"] == "unknown")
    ok("the owner's product is listed", [p["name"] for p in call("select public.seller_products(%s)", shop["seller_id"])] == ["چای"])
    ok("no review before paying", call("select public.seller_review_add(%s, %s, 5, 'خوب')", b["token"], shop["seller_id"])["reason"] == "no_purchase")
    paid = call("select public.wallet_send(%s, %s, 50000, 'request-0004', 'purchase')", b["token"], wa["wallet_code"])
    ok("paying an approved shop goes through", paid["ok"] is True)
    ok("a review after paying is taken", call("select public.seller_review_add(%s, %s, 5, 'خوب')", b["token"], shop["seller_id"])["ok"] is True)
    ok("a second review is refused", call("select public.seller_review_add(%s, %s, 4, '')", b["token"], shop["seller_id"])["reason"] == "already_reviewed")
    cur.execute("reset role")

    # Mission and quiz points: paid by the server's own table, once per period, only to who may do it; quiz capped.
    mission = lambda who, mid, eid=None: call("select public.submit_points(%s, %s::jsonb)", who["token"], json.dumps(
        [{"id": eid or str(uuid.uuid4()), "kind": "mission", "mission_id": mid, "at": when(1)}]))
    before = call("select public.app_me(%s)", b["token"])["points"]
    first_claim = mission(b, "chat_daily")
    mission(b, "chat_daily")
    ok("a mission pays its points once per day", len(first_claim["accepted"]) == 1
       and call("select public.app_me(%s)", b["token"])["points"] == before + 10)
    ok("an unknown mission is refused", mission(b, "made_up")["refused"] != [])
    quiz = lambda who, amount: call("select public.submit_points(%s, %s::jsonb)", who["token"], json.dumps(
        [{"id": str(uuid.uuid4()), "kind": "quiz", "amount": amount, "at": when(1)}]))
    ok("a right answer pays at most 4 points", quiz(b, 4)["accepted"] != [] and quiz(b, 9)["refused"] != []
       and call("select public.app_me(%s)", b["token"])["points"] == before + 14)
    guest = call("select public.app_register(%s, 97)", "test-device-dddd")
    ok("a guest earns no quiz or Pro mission points", quiz(guest, 4)["refused"] != [] and mission(guest, "chat_daily")["refused"] != [])

    # Verification step 1 (Shahkar): the parts that need no paid call.
    ok("national codes are checked by their check digit",
       call("select public.valid_national_code('0013542419')") is True and call("select public.valid_national_code('0013542418')") is False
       and call("select public.valid_national_code('1111111111')") is False)
    ok("Ehrazino's answers are read", call("select public.shahkar_outcome(200, %s::jsonb)", '{"ok":true,"data":{"matched":true}}') == "matched"
       and call("select public.shahkar_outcome(200, %s::jsonb)", '{"ok":true,"data":{"matched":false}}') == "not_matched"
       and call("select public.shahkar_outcome(402, %s::jsonb)", '{"ok":false}') == "error"
       and call("select public.shahkar_outcome(null, null)") == "error")
    if call("select to_regprocedure('public.login_flow(text,text,text,text,text)') is not null"):
        ok("legacy direct Shahkar cannot bypass OTP",
           not call("select has_function_privilege('anon','public.kyc_shahkar(text,text,text)','execute')"))
        if "--login-v4" in sys.argv:
            ok("v4 is callable", call("select has_function_privilege('anon','public.login_flow_v4(text,text,text,text,text,text,text,uuid,boolean)','execute')"))
            ok("paid worker is private", not call("select has_function_privilege('anon','metromax_private.run_account_job()','execute')"))
        ok("login RPC is present", call("select has_function_privilege('anon','public.login_flow(text,text,text,text,text)','execute')"))
    else:
        kyc = lambda who, code, mobile: call("select public.kyc_shahkar(%s, %s, %s)", who["token"], code, mobile)
        ok("a guest cannot use the legacy paid verification endpoint", kyc(guest, "0084575948", "09121111111")["reason"] == "no_pro"
           and call("select public.app_me(%s)", guest["token"])["paid_pro"] is False)
        cur.execute("reset role")
        cur.execute("insert into public.subscription(user_id, source, starts_at, ends_at) values (%s, 'points', now(), now() + interval '1 day')", (guest["user_id"],))
        cur.execute("set local role anon")
        ok("Pro bought with points does not allow verifying", kyc(guest, "0084575948", "09121111111")["reason"] == "no_pro")
        cur.execute("reset role")
        cur.execute("insert into public.subscription(user_id, source, starts_at, ends_at) values (%s, 'purchase', now(), now() + interval '30 days')", (guest["user_id"],))
        cur.execute("set local role anon")
        ok("a bought subscription shows as paid", call("select public.app_me(%s)", guest["token"])["paid_pro"] is True)
        ok("bad numbers are refused before any paid call", kyc(guest, "0013542418", "09120000000")["reason"] == "invalid"
           and kyc(guest, "0013542419", "0912")["reason"] == "invalid")
        ok("a verified person is not verified again", kyc(b, "0013542419", "09120000000")["reason"] == "already")
        cur.execute("reset role")
        cur.execute("update public.app_user set national_code_hash = extensions.hmac('0013542419', public.kyc_secret('kyc_hmac_key'), 'sha256') where user_id = %s", (b["user_id"],))
        cur.execute("set local role anon")
        ok("numbers that verify another account are refused", kyc(guest, "۰۰۱۳۵۴۲۴۱۹", "09121111111")["reason"] == "taken")
        cur.execute("reset role")
        for _ in range(3):
            cur.execute("insert into public.kyc_attempt(user_id, outcome) values (%s, 'not_matched')", (guest["user_id"],))
        cur.execute("set local role anon")
        ok("three tries a day, then no more paid calls", kyc(guest, "0084575948", "09121111111")["reason"] == "too_many")
        cur.execute("reset role")
        cur.execute("update public.subscription set ends_at = now() - interval '1 second', starts_at = now() - interval '1 day' where user_id = %s", (guest["user_id"],))
        cur.execute("set local role anon")
        ok("verifying needs a subscription that is not a gift", kyc(guest, "0084575948", "09121111111")["reason"] == "no_pro")

    # Points for Pro: from the server's own points, kept apart (the rank does not drop), refused when short.
    ok("too few points buy no Pro", call("select public.points_to_pro(%s, 1)", same_phone["token"])["reason"] == "not_enough")
    cur.execute("reset role")
    cur.execute("insert into public.point_entry(user_id, amount, reason, source_id) values (%s, 1000, 'trip', 'test-gift')", (same_phone["user_id"],))
    cur.execute("set local role anon")
    before = call("select public.app_me(%s)", same_phone["token"])
    bought = call("select public.points_to_pro(%s, 1)", same_phone["token"])
    after = call("select public.app_me(%s)", same_phone["token"])
    ok("1000 points buy a day of Pro; the points and rank stay, the spent ones are counted",
       bought["ok"] is True and after["points"] == before["points"] and after["points_spent"] == 1000 and after["rank"] == before["rank"])
    ok("the same points cannot buy twice", call("select public.points_to_pro(%s, 1)", same_phone["token"])["reason"] == "not_enough")
    cur.execute("reset role")

    # Each call uses a separate passenger's token, just as on two installations.
    cur.execute("reset role")
    cur.execute("savepoint room_test")
    players = [call("select public.app_register(%s,115)", "room-test-" + uuid.uuid4().hex) for _ in range(3)]
    cur.execute("update public.app_user set kyc_level=1 where user_id=any(%s)", ([p["user_id"] for p in players[:2]],))
    cur.execute("set local role anon")
    room_id = "duel-" + uuid.uuid4().hex
    room_data = json.dumps({"room_id":room_id,"kind":"station","city_id":"tehran","station_id":s1})
    def duel(player, action, game=0, cell=-1, revision=-1):
        return call("select public.room_duel_play(%s,%s,%s,%s,%s,%s)",players[player]["token"],room_id,action,game,cell,revision)
    for sender, reader in [(0,1),(1,0)]:
        message = call("select public.chat_send(%s,%s::jsonb,'tester','hello')",players[sender]["token"],room_data)
        messages = call("select public.chat_messages(%s,%s,%s)",players[reader]["token"],room_id,message["message_id"]-1)
        ok("other client receives message " + str(sender), len(messages)==1 and messages[0]["body"]=="hello" and not messages[0]["mine"])
    ok("chat rooms isolate replies",call("select public.chat_messages(%s,%s,0)",players[1]["token"],room_id+"-other")==[])
    game = duel(0,"join")["id"]
    ok("second passenger joins the same board", duel(1,"join")["id"]==game and duel(0,"read",game)["ready"])
    ok("third passenger cannot read the board", "error" in duel(2,"read",game))
    ok("a move out of turn is rejected",duel(1,"move",game,0,0)["board"]==".........")
    duel(0,"move",game,0,0)
    ok("a repeated move cannot change the board",duel(0,"move",game,2,0)["board"]=="X........")
    ok("rejoining resumes the match",duel(0,"join")["id"]==game)
    for turn, cell in enumerate([3,1,4,2],start=1):
        board=duel(turn%2,"move",game,cell,turn)
    ok("both clients see the win",board["winner"]=="X" and duel(1,"read",game)["board"]==board["board"])
    cur.execute("rollback to savepoint room_test")
    # Signatures: the server's subscription signature checks out with the app's public key; nothing newer to download.
    from signing import private_key
    cur.execute("set local role anon")
    ent = call("select public.app_entitlement(%s)", b["token"])
    message = f"metromax-entitlement-v1|{ent['user_id']}|{ent['pro_until_ms']}|{ent['server_time_ms']}".encode()
    try:
        private_key().public_key().verify(bytes.fromhex(ent["signature"]), message)
        good = ent["pro_until_ms"] > 0
    except Exception:
        good = False
    ok("the signed subscription verifies with the app's key", good)
    try:
        private_key().public_key().verify(bytes.fromhex(ent["signature"]), message.replace(b"|", b"|9", 1))
        ok("a changed subscription fails the check", False)
    except Exception:
        ok("a changed subscription fails the check", True)
    ok("no newer routes for a current guest", call(
        "select public.verified_reference(%s, 9223372036854775807, 139)", guest["token"]) is None)
    cur.execute("reset role")
    return report


def main() -> None:
    schema = (HERE / "schema_v2.sql").read_text(encoding="utf-8")
    if "--login-v3" in sys.argv:
        raise SystemExit("Login v3 is retired. Review docs/LOGIN_V4.md before selecting --login-v4.")
    if "--login-v4" in sys.argv:
        for filename in ("login_v3.sql", "otp_daily.sql", "account_jobs.sql", "login_flow.sql", "provider_balance.sql", "deliver_sms_smsir.sql", "account_worker_role.sql"):
            schema += "\n" + (HERE / filename).read_text(encoding="utf-8")
    dry = "--dry-run" in sys.argv
    if "--check" not in sys.argv and "--yes" not in sys.argv and not dry:
        print(schema)
        print(f"-- seed: {len(SETTINGS)} settings, {len(LIMITS)} limits, {len(POINT_RULES)} point rules, 100 ranks, {len(ROLES)} roles")
        print("-- nothing was changed; add --yes to apply")
        return
    with connect() as conn:
        if "--yes" in sys.argv or dry:
            with conn.cursor() as cur:
                cur.execute(schema)
                seed(cur)
                missing = describe(cur)
                if missing:
                    sys.exit("no Persian description for: " + ", ".join(missing))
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

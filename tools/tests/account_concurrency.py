# Isolated multi-connection account tests. No production database, SMS or Shahkar.
# Python 3.12 with pgserver and psycopg starts a temporary server, then deletes it:
#   py -3.12 -m venv %TEMP%\metromax-pg
#   %TEMP%\metromax-pg\Scripts\python -m pip install pgserver psycopg
#   %TEMP%\metromax-pg\Scripts\python tools\tests\account_concurrency.py
# METROMAX_TEST_DSN uses an existing local server instead. A Supabase host is refused.
import json
import traceback
import os
import sys
import tempfile
import threading
import time
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

import psycopg
from psycopg import ClientCursor

ROOT = Path(__file__).resolve().parents[2]
PUBLISH = ROOT / "tools" / "publish"
CONNECTIONS = 8
WORKER_ERRORS = []


def national_code(n):
    body = f"{n:09d}"
    total = sum(int(body[i]) * (10 - i) for i in range(9))
    rest = total % 11
    check = rest if rest < 2 else 11 - rest
    code = body + str(check)
    return national_code(n + 1) if len(set(code)) == 1 else code


def part(schema, start, end):
    i = schema.index(start)
    j = schema.index(end, i)
    if i < 0 or j <= i:
        raise RuntimeError(start)
    return schema[i:j + len(end)]


def function(schema, name):
    return part(schema, "create or replace function " + name + "(", "$$;")


def build_sql():
    schema = (PUBLISH / "schema_v2.sql").read_text(encoding="utf-8")
    files = ["login_v3.sql", "otp_daily.sql", "account_jobs.sql", "login_flow.sql",
             "provider_balance.sql", "deliver_sms_smsir.sql", "account_worker_role.sql"]
    loaded = "\n".join((PUBLISH / name).read_text(encoding="utf-8") for name in files)
    sql = """
create table public.base_setting(setting_id int primary key,name text unique,description text,int_value bigint);
create role anon; create role authenticated;
create schema metromax_private; create schema extensions;
-- This temporary server has no pgcrypto package. The stubs are deterministic stand-ins for the test only.
create function extensions.digest(data bytea, algo text) returns bytea language sql as $$ select decode(md5(data),'hex') $$;
create function extensions.hmac(data text, key text, algo text) returns bytea language sql as $$ select decode(md5(convert_to(data||key,'utf8')),'hex') $$;
create function extensions.gen_random_bytes(n integer) returns bytea language sql as $$
 select substr(decode(md5(random()::text||clock_timestamp()::text),'hex')||decode(md5(random()::text),'hex'),1,n) $$;
create function extensions.pgp_sym_encrypt(data text, key text) returns bytea language sql as $$
 select convert_to(data||'|'||md5(key),'utf8') $$;
create function extensions.pgp_sym_decrypt(data bytea, key text) returns text language sql as $$
 select split_part(convert_from(data,'utf8'),'|',1) $$;
@@APP_USER@@
alter table public.app_user add column app_id text default 'ir.metromax';
@@WELCOME@@
create table public.subscription(user_id bigint,source text,starts_at timestamptz,ends_at timestamptz);
create table public.kyc_attempt(user_id bigint,outcome text,http_status int,request_id text,charged_rial bigint,created_at timestamptz default now());
create function public.pro_until(bigint) returns timestamptz language sql as $$ select max(ends_at) from public.subscription where user_id=$1 $$;
create function public.setting_int(text,integer) returns integer language sql as $$ select $2 $$;
create function public.kyc_secret(text) returns text language sql as $$
 select case $1 when 'smsir_template_id' then '413196' when 'smsir_api_key' then 'mock' else md5($1) end $$;
revoke all on function public.kyc_secret(text) from public,anon,authenticated;
create function public.kyc_shahkar(text,text,text) returns void language sql as $$ select $$;
create type extensions.http_response as (status int,content text);
create type extensions.http_request as (method text,url text,headers text[],mime text,body text);
create function extensions.http_header(text,text) returns text language sql as $$ select '' $$;
create function extensions.http_set_curlopt(text,text) returns boolean language sql as $$ select true $$;
create table public.provider_calls(kind text);
create sequence public.sms_issued;
create sequence public.kyc_issued;
create table public.http_mode(kind text primary key, mode text not null);
insert into public.http_mode values ('sms','go'),('kyc','go');
create table public.http_last(kind text primary key, body text);
create function extensions.http(extensions.http_request) returns extensions.http_response language plpgsql as $$
declare mode text;
begin
 if $1.url like '%/v1/credit' then return row(200,'{"status":1,"data":100}'::text); end if;
 if $1.url like '%/v1/balance/' then return row(200,'{"ok":true,"data":{"balanceRial":10}}'::text); end if;
 if $1.url like '%/send/verify' then
   select http_mode.mode into mode from public.http_mode where kind='sms';
   if mode='sleep_before' then perform pg_sleep(30); end if;
   perform nextval('public.sms_issued');
   insert into public.provider_calls(kind) values ('sms');
   insert into public.http_last values ('sms',$1.body) on conflict(kind) do update set body=excluded.body;
   if mode='sleep_after' then perform pg_sleep(30); end if;
   if mode='overlap' then perform pg_sleep(1); end if;
   return row(200,'{"status":1,"data":{"cost":2}}'::text);
 end if;
 if $1.url like '%shahkar%' then
   select http_mode.mode into mode from public.http_mode where kind='kyc';
   if mode='sleep_before' then perform pg_sleep(30); end if;
   perform nextval('public.kyc_issued');
   insert into public.provider_calls(kind) values ('kyc');
   if mode='sleep_after' then perform pg_sleep(30); end if;
   return row(200,'{"ok":true,"data":{"matched":true},"billing":{"amountRial":1,"balanceRial":9}}'::text);
 end if;
 return row(500,'{}'::text);
end $$;
""" + "\n".join([
        function(schema, "public.app_token_hash"),
        function(schema, "public.valid_national_code"),
        function(schema, "public.grant_welcome"),
        function(schema, "public.is_pro"),
        function(schema, "public.shahkar_outcome"),
        function(schema, "metromax_private.finish_verified_login"),
        loaded,
        "update metromax_private.account_budget set halted=false, halt_sms=false, halt_shahkar=false;",
    ])
    return (sql.replace("@@APP_USER@@", part(schema, "create table if not exists public.app_user (", ");"))
            .replace("@@WELCOME@@", part(schema, "create table if not exists metromax_private.identity_welcome (", ");")))


class Harness:
    def __init__(self, dsn):
        self.dsn = dsn
        self.n = 1000
        self.results = []

    def connect(self, autocommit=True):
        return psycopg.connect(self.dsn, autocommit=autocommit)

    def one(self, sql, args=()):
        with self.connect() as conn:
            cursor = conn.execute(sql, args)
            if cursor.description is None:
                return None
            row = cursor.fetchone()
            return None if row is None else row[0]

    def issued(self, kind):
        seq = "public.sms_issued" if kind == "sms" else "public.kyc_issued"
        last, called = self.one(f"select last_value, is_called from {seq}").split() if False else (None, None)
        with self.connect() as conn:
            last, called = conn.execute(f"select last_value, is_called from {seq}").fetchone()
        return int(last) if called else 0

    def jobs(self, state=None):
        if state is None:
            return self.one("select count(*) from metromax_private.account_job")
        return self.one("select count(*) from metromax_private.account_job where state=%s", (state,))

    def check(self, name, actual, expected):
        self.results.append((name, expected, actual))
        if actual != expected:
            raise AssertionError(f"{name}: expected {expected}, actual {actual}")

    def guest(self, name):
        return self.one(
            "insert into public.app_user(device_id,token_hash) values(%s,public.app_token_hash(%s)) returning user_id",
            (name, name))

    def fresh(self):
        self.n += 1
        token = f"phone-{self.n:05d}"
        return token, national_code(self.n), f"0912{self.n:07d}", self.guest(token)

    def wipe(self):
        with self.connect() as conn:
            conn.execute("""
                truncate metromax_private.account_job, metromax_private.otp_daily, metromax_private.otp_budget,
                  metromax_private.challenge, metromax_private.attempt, metromax_private.login_grant,
                  metromax_private.login_limit, metromax_private.provider_charge, metromax_private.provider_balance,
                  metromax_private.provider_balance_history, metromax_private.account_dispatch_claim, public.kyc_attempt, public.provider_calls
            """)
            conn.execute("update public.http_mode set mode='go'")
            conn.execute("select setval('public.sms_issued',1,false), setval('public.kyc_issued',1,false)")
            conn.execute("""update metromax_private.account_budget
                set halted=false, halt_sms=false, halt_shahkar=false""")

    def flow(self, token, nid, mobile, purpose="register", code=None):
        with self.connect() as conn:
            row = conn.execute(
                "select public.login_flow_v4(%s::text,%s::text,%s::text,%s::text,%s::text)",
                (token, nid, mobile, purpose, code)).fetchone()[0]
        if isinstance(row, str):
            row = json.loads(row)
        return row

    def parallel_register(self, pairs):
        def once(item):
            token, nid, mobile = item
            try:
                row = self.flow(token, nid, mobile)
            except Exception as exc:
                return "error:" + exc.__class__.__name__ + ":" + str(exc).splitlines()[0][:180]
            if row.get("job"):
                return "job"
            return row.get("reason") or "other"
        with ThreadPoolExecutor(max_workers=len(pairs)) as pool:
            return list(pool.map(once, pairs))

    def run_job(self):
        with self.connect() as conn:
            conn.execute("call metromax_private.run_scheduled_account_job()")

    def seed_budget(self, key_sql, used):
        self.one(
            f"""insert into metromax_private.otp_budget(bucket,day_id,used)
                values (({key_sql}), metromax_private.otp_day(), %s)""",
            (used,))


def open_server():
    dsn = os.environ.get("METROMAX_TEST_DSN", "")
    if dsn:
        if "supabase" in dsn.lower():
            raise SystemExit("refusing a Supabase host")
        return dsn, None
    import pgserver
    import shutil
    import tzdata
    source = Path(tzdata.__file__).parent / "zoneinfo"
    destination = Path(pgserver.__file__).parent / "pginstall" / "share" / "postgresql" / "timezone"
    destination.mkdir(parents=True, exist_ok=True)
    for item in source.iterdir():
        target = destination / item.name
        if item.is_dir():
            shutil.copytree(item, target, dirs_exist_ok=True)
        elif not target.exists():
            shutil.copy2(item, target)
    folder = Path(tempfile.mkdtemp(prefix="metromax-pg-"))
    server = pgserver.get_server(folder, cleanup_mode="delete")
    return server.get_uri("postgres"), server


def terminate_workers(dsn):
    with psycopg.connect(dsn, autocommit=True) as conn:
        conn.execute("""select pg_terminate_backend(pid) from pg_stat_activity
            where application_name='metromax-worker' and pid<>pg_backend_pid()""")


def start_worker(dsn):
    box = {}

    def run():
        try:
            with psycopg.connect(dsn, autocommit=True) as conn:
                conn.execute("set application_name='metromax-worker'")
                conn.execute("call metromax_private.run_scheduled_account_job()")
            box["done"] = True
        except Exception as exc:
            box["error"] = exc.__class__.__name__
            WORKER_ERRORS.append(str(exc).splitlines()[0][:300])

    thread = threading.Thread(target=run)
    thread.start()
    return thread


def wait_for(harness, sql, pred, label):
    for _ in range(80):
        with harness.connect() as conn:
            row = conn.execute(sql).fetchone()
        if pred(row):
            return row
        time.sleep(0.1)
    raise AssertionError("timed out waiting for " + label)


def main():
    dsn, server = open_server()
    harness = Harness(dsn)
    try:
        with psycopg.connect(dsn, autocommit=True, cursor_factory=ClientCursor) as conn:
            version = conn.execute("show server_version").fetchone()[0]
            conn.execute(build_sql())
        print(f"postgres {version}; concurrent connections {CONNECTIONS}")
        quota(harness)
        workers(harness)
        crashes(harness)
        halt(harness)
        security(harness)
        monitoring(harness)
    finally:
        if server is not None:
            server.cleanup()
    print("PASS isolated postgres")
    for name, expected, actual in harness.results:
        print(f"  {name}: expected {expected}, actual {actual}")


def quota(h):
    h.wipe()
    token, nid, mobile, _ = h.fresh()
    # One identity and one phone, each request from its own session.
    pairs = []
    for _ in range(CONNECTIONS):
        other, _, _, _ = h.fresh()
        pairs.append((other, nid, mobile))
    reasons = h.parallel_register(pairs)
    if h.jobs() != 1:
        raise AssertionError(f"same identity jobs {h.jobs()} reasons {reasons}")
    h.check("same identity jobs", h.jobs(), 1)
    h.check("same identity sms issued", h.issued("sms"), 0)
    h.check("same identity accepted", reasons.count("job"), 1)

    h.wipe()
    phone = f"0912{h.n:07d}"
    h.n += 1
    pairs = []
    for _ in range(CONNECTIONS):
        token, nid, _, _ = h.fresh()
        pairs.append((token, nid, phone))
    h.seed_budget("extensions.hmac(%s, public.kyc_secret('kyc_hmac_key'), 'sha256')" % "'%s'" % phone, 9)
    reasons = h.parallel_register(pairs)
    h.check("same mobile jobs", h.jobs(), 1)
    h.check("same mobile accepted", reasons.count("job"), 1)
    h.check("same mobile sms issued", h.issued("sms"), 0)

    h.wipe()
    device = "device-cap-01"
    h.one("""insert into metromax_private.otp_budget(bucket,day_id,used)
        values (extensions.hmac('device:'||%s, public.kyc_secret('kyc_hmac_key'), 'sha256'),
                metromax_private.otp_day(), 9)""", (device,))
    pairs = []
    for _ in range(CONNECTIONS):
        h.n += 1
        token = device
        # Distinct sessions on one device id: token differs, device_id is shared.
        token = f"devcap{h.n:05d}"
        h.one("""insert into public.app_user(device_id,token_hash)
            values (%s, public.app_token_hash(%s))""", (device, token))
        pairs.append((token, national_code(h.n), f"0913{h.n:07d}"))
    reasons = h.parallel_register(pairs)
    h.check("same device jobs", h.jobs(), 1)
    h.check("same device accepted", reasons.count("job"), 1)

    h.wipe()
    h.one("""insert into metromax_private.otp_budget(bucket,day_id,used)
        values (extensions.hmac('system', public.kyc_secret('kyc_hmac_key'), 'sha256'),
                metromax_private.otp_day(), 199)""")
    pairs = [h.fresh()[:3] for _ in range(CONNECTIONS)]
    reasons = h.parallel_register(pairs)
    used = h.one("""select used from metromax_private.otp_budget
        where bucket=extensions.hmac('system', public.kyc_secret('kyc_hmac_key'), 'sha256')""")
    h.check("system cap jobs", h.jobs(), 1)
    h.check("system cap used", used, 200)
    h.check("system cap accepted", reasons.count("job"), 1)
    h.check("system cap sms issued", h.issued("sms"), 0)

    h.wipe()
    token, nid, mobile, uid = h.fresh()
    h.one("""insert into metromax_private.otp_daily
        values (extensions.hmac(%s, public.kyc_secret('kyc_hmac_key'), 'sha256'),
                metromax_private.otp_day(), 0, 5, 5, now()-interval '2 minutes')""", (nid,))
    pairs = [(token, nid, mobile)]
    for _ in range(CONNECTIONS - 1):
        other, _, _, _ = h.fresh()
        pairs.append((other, nid, mobile))
    reasons = h.parallel_register(pairs)
    h.check("identity daily jobs", h.jobs(), 0)
    h.check("identity daily accepted", reasons.count("job"), 0)
    h.check("identity daily only wait or cap", set(reasons) <= {"too_many", "wait"}, True)
    h.check("identity daily cap answered", "too_many" in reasons, True)

    shahkar(h)


def shahkar(h):
    h.wipe()
    token, nid, mobile, uid = h.fresh()
    h.one("insert into public.kyc_attempt(user_id,outcome) select %s,'error' from generate_series(1,2)", (uid,))

    def reserve(i):
        with h.connect() as conn:
            row = conn.execute("""
                select metromax_private.reserve_account('kyc','register', u,
                  extensions.hmac(%s::text, public.kyc_secret('kyc_hmac_key'), 'sha256'),
                  extensions.hmac(%s::text, public.kyc_secret('kyc_hmac_key'), 'sha256'),
                  gen_random_uuid(), jsonb_build_object('national',%s::text,'mobile',%s::text))
                from public.app_user u where user_id=%s::bigint""",
                (nid, f"0914{h.n+i:07d}", nid, f"0914{h.n+i:07d}", uid)).fetchone()[0]
        if isinstance(row, str):
            row = json.loads(row)
        return "job" if row.get("job") else row.get("reason")

    with ThreadPoolExecutor(max_workers=CONNECTIONS) as pool:
        reasons = list(pool.map(reserve, range(CONNECTIONS)))
    h.check("shahkar identity jobs", h.jobs(), 1)
    h.check("shahkar identity accepted", reasons.count("job"), 1)
    h.check("shahkar identity calls", h.issued("kyc"), 0)

    h.wipe()
    token, nid, mobile, uid = h.fresh()
    other = h.fresh()[3]
    h.one("insert into public.kyc_attempt(user_id,outcome) select %s,'matched' from generate_series(1,199)", (other,))
    with ThreadPoolExecutor(max_workers=CONNECTIONS) as pool:
        reasons = list(pool.map(reserve, range(CONNECTIONS)))
    h.check("shahkar system jobs", h.jobs(), 1)
    h.check("shahkar system accepted", reasons.count("job"), 1)

    h.wipe()
    sessions = [h.fresh() for _ in range(CONNECTIONS)]
    nid = sessions[0][1]
    phone = sessions[0][2]

    def same_identity(item):
        token, _, _, uid = item
        with h.connect() as conn:
            row = conn.execute("""
                select metromax_private.reserve_account('kyc','register', u,
                  extensions.hmac(%s::text, public.kyc_secret('kyc_hmac_key'), 'sha256'),
                  extensions.hmac(%s::text, public.kyc_secret('kyc_hmac_key'), 'sha256'),
                  gen_random_uuid(), '{}'::jsonb)
                from public.app_user u where user_id=%s::bigint""", (nid, phone, uid)).fetchone()[0]
        if isinstance(row, str):
            row = json.loads(row)
        return "job" if row.get("job") else row.get("reason")

    with ThreadPoolExecutor(max_workers=CONNECTIONS) as pool:
        reasons = list(pool.map(same_identity, sessions))
    h.check("parallel shahkar sessions jobs", h.jobs(), 1)
    h.check("parallel shahkar sessions accepted", reasons.count("job"), 1)


def workers(h):
    h.wipe()
    with h.connect() as conn:
        conn.execute("update public.http_mode set mode='overlap' where kind='sms'")
    jobs = [h.fresh()[:3] for _ in range(2)]
    for token, nid, mobile in jobs:
        row = h.flow(token, nid, mobile)
        if not row.get("job"):
            raise AssertionError(row)
    threads = [start_worker(h.dsn), start_worker(h.dsn)]
    for thread in threads:
        thread.join(20)
    if h.issued("sms") != 2:
        states = h.one("select string_agg(state, ',') from metromax_private.account_job")
        raise AssertionError(f"two workers sms states={states} errors={WORKER_ERRORS}")
    h.check("two workers sms", h.issued("sms"), 2)
    h.check("two workers done", h.jobs("done"), 2)
    h.check("two workers committed calls", h.one("select count(*) from public.provider_calls where kind='sms'"), 2)

    h.wipe()
    token, nid, mobile, _ = h.fresh()
    row = h.flow(token, nid, mobile)
    if not row.get("job"):
        raise AssertionError(row)
    threads = [start_worker(h.dsn), start_worker(h.dsn)]
    for thread in threads:
        thread.join(20)
    h.check("one job two workers sms", h.issued("sms"), 1)
    h.check("one job two workers done", h.jobs("done"), 1)


def crashes(h):
    h.wipe()
    token, nid, mobile, _ = h.fresh()
    row = h.flow(token, nid, mobile)
    if not row.get("job"):
        raise AssertionError(row)
    h.one("""insert into metromax_private.login_grant values
        (extensions.gen_random_bytes(16), extensions.gen_random_bytes(16), extensions.gen_random_bytes(16),
         1, 'register', extensions.gen_random_bytes(16), now()-interval '1 minute')""")
    lock = h.connect(autocommit=False)
    lock.execute("select identity_hash from metromax_private.login_grant for update")
    thread = start_worker(h.dsn)
    wait_for(h, """select count(*) from pg_stat_activity
        where application_name='metromax-worker' and wait_event_type='Lock'""", lambda row: row[0] == 1, "lock")
    terminate_workers(h.dsn)
    thread.join(10)
    lock.rollback()
    lock.close()
    h.check("killed before dispatching state", h.jobs("queued"), 1)
    h.check("killed before dispatching sms", h.issued("sms"), 0)
    h.run_job()
    h.check("restart after early kill sms", h.issued("sms"), 1)
    h.check("restart after early kill done", h.jobs("done"), 1)

    def kill_during(mode, issued_at_kill):
        h.wipe()
        token, nid, mobile, _ = h.fresh()
        row = h.flow(token, nid, mobile)
        if not row.get("job"):
            raise AssertionError(row)
        h.one("update public.http_mode set mode=%s where kind='sms'", (mode,))
        thread = start_worker(h.dsn)
        wait_for(h, "select count(*) from metromax_private.account_job where state='dispatching'",
                 lambda row: row[0] == 1, mode)
        if issued_at_kill:
            wait_for(h, "select last_value, is_called from public.sms_issued",
                     lambda row: row[1] and int(row[0]) == 1, "issued")
        terminate_workers(h.dsn)
        thread.join(10)
        h.one("update public.http_mode set mode='go' where kind='sms'")
        h.one("""update metromax_private.account_job set created=now()-interval '4 minutes'
            where state='dispatching'""")
        h.run_job()
        h.run_job()

    kill_during("sleep_before", False)
    h.check("killed before http state", h.jobs("unknown"), 1)
    h.check("killed before http sms", h.issued("sms"), 0)
    kill_during("sleep_after", True)
    h.check("killed after http state", h.jobs("unknown"), 1)
    h.check("killed after http sms", h.issued("sms"), 1)
    h.check("killed after http no committed charge",
            h.one("select count(*) from metromax_private.provider_charge"), 0)
    h.run_job()
    h.check("unknown is not sent again", h.issued("sms"), 1)

    h.wipe()
    token, nid, mobile, _ = h.fresh()
    row = h.flow(token, nid, mobile)
    if not row.get("job"):
        raise AssertionError(row)
    h.run_job()
    h.run_job()
    h.check("committed result sms", h.issued("sms"), 1)
    h.check("committed result done", h.jobs("done"), 1)
    h.check("committed result charge",
            h.one("select count(*) from metromax_private.provider_charge where known and amount=2 and unit='credit'"), 1)


def halt(h):
    h.wipe()
    token, nid, mobile, _ = h.fresh()
    row = h.flow(token, nid, mobile)
    if not row.get("job"):
        raise AssertionError(row)
    h.one("update metromax_private.account_budget set halted=true")
    h.run_job()
    h.check("halted keeps queue", h.jobs("queued"), 1)
    h.check("halted sends nothing", h.issued("sms"), 0)
    h.one("update metromax_private.account_job set created=now()-interval '2 minutes'")
    h.run_job()
    h.check("expired while halted", h.jobs("expired"), 1)
    h.one("update metromax_private.account_budget set halted=false")
    h.run_job()
    h.check("expired job is not sent later", h.issued("sms"), 0)

    h.wipe()
    h.one("update metromax_private.account_budget set halt_sms=true")
    token, nid, mobile, _ = h.fresh()
    blocked = h.flow(token, nid, mobile)
    h.check("halt_sms reason", blocked.get("reason"), "unavailable")
    h.check("halt_sms jobs", h.jobs(), 0)
    h.check("halt_sms daily rows", h.one("select count(*) from metromax_private.otp_daily"), 0)

    h.wipe()
    h.one("update metromax_private.account_budget set halt_shahkar=true")
    token, nid, mobile, _ = h.fresh()
    blocked = h.flow(token, nid, mobile)
    h.check("halt_shahkar blocks register sms", blocked.get("reason"), "unavailable")
    h.check("halt_shahkar jobs", h.jobs(), 0)


def security(h):
    h.wipe()
    token, nid, mobile, uid = h.fresh()
    other, _, _, _ = h.fresh()
    row = h.flow(token, nid, mobile)
    job = row.get("job")
    if not job:
        raise AssertionError(row)
    status = h.one("select public.account_status(%s,%s)", (other, job))
    if isinstance(status, str):
        status = json.loads(status)
    h.check("other session receipt", status.get("reason"), "expired")
    h.one("update public.app_user set token_hash=extensions.gen_random_bytes(32) where user_id=%s", (uid,))
    h.run_job()
    h.check("changed account is not sent", h.issued("sms"), 0)
    h.check("changed account expired", h.jobs("expired"), 1)

    h.wipe()
    token, nid, mobile, _ = h.fresh()
    row = h.flow(token, nid, mobile)
    h.run_job()
    body = json.loads(h.one("select body from public.http_last where kind='sms'"))
    pin = body["parameters"][0]["value"]
    proved = h.flow(token, nid, mobile, code=pin)
    again = h.flow(token, nid, mobile, code=pin)
    h.check("otp reuse", again.get("reason"), "expired")
    h.check("otp proved once", bool(proved.get("job")), True)
    h.check("otp reuse sends no sms", h.issued("sms"), 1)

    with h.connect() as conn:
        conn.execute("set role anon")
        denied = False
        try:
            conn.execute("call metromax_private.run_account_job()")
        except psycopg.Error:
            denied = True
        h.check("anon cannot run worker", denied, True)
        denied = False
        try:
            conn.execute("select * from metromax_private.provider_monitor")
        except psycopg.Error:
            denied = True
        h.check("anon cannot read monitor", denied, True)
    with h.connect() as conn:
        conn.execute("set role metromax_monitor")
        conn.execute("select * from metromax_private.provider_daily_spend")
        denied = False
        try:
            conn.execute("select * from metromax_private.provider_charge")
        except psycopg.Error:
            denied = True
        h.check("monitor role cannot read charge table", denied, True)
    with h.connect() as conn:
        conn.execute("set role authenticated")
        denied = False
        try:
            conn.execute("select public.admin_provider_monitor()")
        except psycopg.Error:
            denied = True
        h.check("authenticated is not an administrator", denied, True)


def monitoring(h):
    h.wipe()
    token, nid, mobile, _ = h.fresh()
    row = h.flow(token, nid, mobile)
    h.run_job()
    body = json.loads(h.one("select body from public.http_last where kind='sms'"))
    pin = body["parameters"][0]["value"]
    proved = h.flow(token, nid, mobile, code=pin)
    if not proved.get("job"):
        raise AssertionError(proved)
    h.run_job()
    rows = []
    with h.connect() as conn:
        rows = conn.execute("""select provider, unit, request_count, known_charge_count,
            unknown_charge_count, total_known_amount
            from metromax_private.provider_daily_spend order by provider""").fetchall()
    h.check("daily providers stay separate", len(rows), 2)
    by_unit = {row[1]: (row[0], int(row[2]), int(row[3]), row[5]) for row in rows}
    h.check("sms credit total", by_unit["credit"][3], 2)
    h.check("shahkar rial total", by_unit["rial"][3], 1)
    columns = h.one("""select string_agg(column_name, ',' order by column_name)
        from information_schema.columns where table_schema='metromax_private' and table_name='provider_charge'""")
    h.check("charge table has no identity", "national" not in columns and "mobile" not in columns, True)


if __name__ == "__main__":
    try:
        main()
    except Exception as exc:
        traceback.print_exc()
        print("FAIL", exc)
        sys.exit(1)

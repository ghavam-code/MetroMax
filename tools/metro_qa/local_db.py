"""No production connection or credentials. Disposable PostgreSQL with synthetic data only."""
import tempfile
from pathlib import Path

SQL = Path(__file__).resolve().parents[1] / "publish"


def exercise():
    import sys
    sys.path.insert(0, str(SQL))
    from update_release import change
    import pgserver
    import psycopg
    with tempfile.TemporaryDirectory() as tmp:
        server = pgserver.get_server(Path(tmp) / "db")
        try:
            with psycopg.connect(server.get_uri()) as db:
                db.execute("""
                    create role anon; create role authenticated;
                    create schema metromax_private;
                    create table public.base_setting(setting_id integer primary key, name text unique not null,
                       description text not null, text_value text, updated_at timestamptz default now());
                    create table public.app_user(user_id bigint primary key, kyc_level int,
                       status text, token_hash text, device_id text);
                    insert into public.app_user values (1,1,'active','fakeA','device_test1'),(2,1,'active','fakeB','device_test2');
                    create function public.app_caller(text) returns public.app_user language sql as
                       'select * from public.app_user where token_hash=$1';
                    create table public.phone_uploads(phone_id text,app_version text,file_name text,contents jsonb);
                """)
                db.execute((SQL / "recording_access.sql").read_text(encoding="utf-8-sig"))
                db.execute("insert into metromax_private.recording_owner(user_id) values(1)")
                db.commit()
                migrate = (SQL / "update_setting.sql").read_text(encoding="utf8")
                for name in ("1.1.178", "1.1.179"):
                    db.execute("select set_config('metromax.verified_version',%s,true)", (name,))
                    db.execute(migrate)
                if db.execute("select text_value from public.base_setting").fetchall() != [("1.1.178",)]:
                    raise AssertionError("migration overwrote owner setting")
                db.rollback()
                if db.execute("select count(*) from public.base_setting").fetchone()[0]:
                    raise AssertionError("rollback failed")

                for target, previous, rollback, result in [
                    ("1.1.178", "missing", False, "updated"),
                    ("1.1.178", "missing", False, "unchanged"),
                    ("1.1.179", "1.1.178", False, "updated"),
                    ("1.1.178", "1.1.179", True, "restored"),
                ]:
                    if change(db, target, previous, rollback) != result:
                        raise AssertionError("incorrect setting transition")
                for target, expected in [("1.1.179", "missing"), ("1.1.177", "1.1.178")]:
                    try:
                        change(db, target, expected)
                    except ValueError:
                        continue
                    raise AssertionError("unexpected overwrite")

                def submit(who="fakeA", contents='{"synthetic":1}'):
                    return db.execute("select public.submit_recording(%s,'1.1.178','dummy.json',%s::jsonb)",
                                      (who, contents)).fetchone()[0]

                submit()  # Discard response, as in a connection loss after commit.
                db.commit()
                if not submit() or submit(contents='{"synthetic":2}'):
                    raise AssertionError("idempotency failure")
                for denied in ("fakeB", "guest"):
                    try:
                        with db.transaction():
                            submit(denied)
                    except psycopg.errors.InsufficientPrivilege:
                        continue
                    raise AssertionError("unauthorized upload")
                if db.execute("select count(*) from public.phone_uploads").fetchone()[0] != 1:
                    raise AssertionError("duplicate upload")
        finally:
            server.cleanup()


if __name__ == "__main__":
    exercise()
    print("PASSED local migration, rollback, retry, content conflict and non-owner rejection")

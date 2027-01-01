"""Two independent fake callers exercise the repository RPC bodies, never a remote database."""
from pathlib import Path
import tempfile
import argparse
import sys
import psycopg
from psycopg.types.json import Jsonb

SQL = Path(__file__).resolve().parents[1] / "publish"


def exercise(bin_dir=None):
    sys.path.insert(0, str(SQL))
    import catalog_archive
    if bin_dir:
        catalog_archive.BIN = bin_dir.resolve(strict=True)
    with tempfile.TemporaryDirectory() as tmp:
        with catalog_archive.local_cluster(Path(tmp) / "db") as uri:
            with psycopg.connect(uri, autocommit=True) as a, psycopg.connect(uri, autocommit=True) as b:
                a.execute("""
                    create role anon; create role authenticated; create schema metromax_private;
                    create table public.app_user(user_id bigint);
                    create function public.app_caller(text) returns public.app_user language sql as
                        'select row($1::bigint)::public.app_user';
                    create function public.feature_allowed(bigint,text) returns boolean language sql as 'select true';
                    create function public.setting_int(text,integer) returns integer language sql as 'select 0';
                    create table public.user_ban(user_id bigint,until timestamptz);
                    create table public.user_block(user_id bigint, blocked_user_id bigint);
                    create table public.banned_word(word text);
                    create table public.chat_room(room_id text primary key, kind text, city_id text,
                        line_id text, trip_no integer, station_id integer, service_date date);
                    create table public.chat_message(message_id bigserial, room_id text, user_id bigint, alias text,
                        body text, status text default 'visible', created_at timestamptz default now());
                """)
                source = (SQL / "schema_v2.sql").read_text(encoding="utf8")
                for name in ("chat_send", "chat_messages"):
                    start = source.index("create or replace function public." + name + "(")
                    a.execute(source[start:source.index("end $$;", start) + len("end $$;")])
                schema, patch = (SQL / "train_room_guard.sql").read_text(encoding="utf8").split("do $guard$", 1)
                a.execute(schema)
                ids = ["train:v2:2027-01-01:L:" + direction + ":1:25" for direction in ("out", "back")]
                for room in ids:
                    a.execute("insert into metromax_private.train_window values(%s,now()-interval '1 minute',now()+interval '1 minute')", (room,))
                for _ in range(2):
                    a.execute("do $guard$" + patch)

                def send(conn, token, room):
                    return conn.execute("select public.chat_send(%s,%s,'Test','fixture')",
                                        (token, Jsonb(dict(kind="train", room_id=room, trip_no=25)))).fetchone()[0]

                def read(room):
                    return b.execute("select public.chat_messages('2',%s,0)", (room,)).fetchone()[0]

                assert send(a, "1", ids[0])["ok"]
                assert len(read(ids[0])) == 1 and not read(ids[1])
                a.execute("update metromax_private.train_window set closes_at=clock_timestamp() where room_id=%s", (ids[0],))
                assert not read(ids[0])
                try:
                    send(b, "2", ids[0])
                except psycopg.errors.RaiseException as err:
                    assert "room_expired" in str(err)
                else:
                    raise AssertionError("expired send accepted")
                assert send(b, "2", ids[1])["ok"] and len(read(ids[1])) == 1



if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--bin", type=Path)
    exercise(parser.parse_args().bin)
    print("PASSED two sessions: send/read, opposite route, closed window, repeat migration")

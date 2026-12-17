"""Run directly with pgserver and psycopg. Always creates a disposable cluster, never takes a DSN."""
import tempfile
import uuid
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

import pgserver
import psycopg
from psycopg.types.json import Jsonb

HERE = Path(__file__).parent
FIXTURES = """
create role anon;
create role authenticated;
create table app_user(user_id bigint, device_id text);
create function app_caller(text) returns app_user language plpgsql as $$
begin
 if $1 is distinct from 'test' then raise exception 'session_ended'; end if;
 return row(1::bigint,'local'::text)::public.app_user;
end $$;
create table stations(station_id int primary key);
insert into stations values(1);
create table ride(ride_id uuid primary key,user_id bigint,device_id text,started_at timestamptz,
 origin_station_id int,destination_station_id int,reached boolean,by_bus boolean,status text,doubt text);
create table ride_visit(ride_id uuid,seq int,station_id int,line_id text,arrived_at timestamptz);
create function ride_doubt(jsonb) returns text language sql as 'select null::text';
create table awards(id uuid primary key);
create function award_ride(bigint,uuid) returns void language plpgsql as $$
begin
 insert into public.awards values($2);
 if $2::text like 'deadbeef%' then raise exception 'private details'; end if;
end $$;
create table mission_def(mission_id text, active boolean, kind text, period text, target int, points int);
create table user_mission(user_id bigint,mission_id text,period_key text,progress int,claimed_at timestamptz,
 unique(user_id,mission_id,period_key));
create table point_entry(user_id bigint, amount int,reason text,source_id text,created_at timestamptz default now(),
 unique(user_id,reason,source_id));
create function setting_int(text,int) returns int language sql as 'select $2';
create function feature_allowed(bigint,text) returns boolean language sql as 'select true';
create function is_administrator() returns boolean language sql as 'select true';
create table "مسیر" ("Key" int, b int, c int, primary key(c,"Key",b));
create table pair(a int,b int,primary key(b,a));
create table nullable(a int unique);
create table stable(a int not null unique);
grant select on all tables in schema public to authenticated;
"""


def exercise(uri):
    with psycopg.connect(uri, autocommit=True) as db:
        db.execute(FIXTURES)
        for script in ('sync_v2_migration.sql', 'admin_order_migration.sql'):
            for _ in range(2):
                db.execute((HERE / script).read_text(encoding="utf-8"))
        keys = dict(db.execute('select table_name,sort_columns from admin_table_overview_v2()'))
        assert keys['مسیر'] == ['c', 'Key', 'b'] and keys['pair'] == ['b', 'a']
        assert keys['nullable'] == [] and keys['stable'] == ['a'] and keys['ride'] == ['ride_id']
        db.execute("create table phone_uploads(phone_id text,file_name text,contents jsonb)")
        for _ in range(2):
            db.execute((HERE / "upload_retry_migration.sql").read_text())
        name = f"metromax-test-20261201-120000-{uuid.uuid4()}.json"
        upload = "insert into phone_uploads values ('local',%s,%s)"
        for _ in range(2):
            db.execute(upload, [name, Jsonb({})])
        assert db.execute("select count(*) from phone_uploads").fetchone()[0] == 1
        try:
            db.execute(upload, [name, Jsonb({"different": True})])
        except psycopg.errors.RaiseException as error:
            assert "recording_conflict" in str(error)
        else:
            raise AssertionError("upload conflict was ignored")
        ride = dict(id=str(uuid.uuid4()), started_at='now', visits=[dict(station_id=1, t='now')])
        broken = dict(ride, id='deadbeef-0000-4000-8000-000000000001')
        submit = "select submit_rides('test',%s)"
        result = db.execute(submit, [Jsonb([ride, ride, broken, {'id': 'bad'}])]).fetchone()[0]
        assert result['version'] == 2 and result['accepted'] == [ride['id']]
        assert result['refused'] == ['bad'] and result['rejected'][0]['reason'] == 'INVALID_PAYLOAD'
        assert result['retry'] == [{'id': broken['id'], 'reason': 'TEMPORARY_SERVER_ERROR'}]
        assert db.execute(submit, [Jsonb([ride])]).fetchone()[0]['accepted'] == [ride['id']]
        for table in ('ride', 'ride_visit', 'awards'):
            assert db.execute(f'select count(*) from {table}').fetchone()[0] == 1
        try:
            db.execute("select submit_rides('bad','[]')")
        except psycopg.errors.RaiseException as error:
            assert 'session_ended' in str(error)
        else:
            raise AssertionError('unauthorized submission')
        event = dict(id=str(uuid.uuid4()), kind='quiz', amount=3, at='now')
        concurrent = dict(ride, id=str(uuid.uuid4()))

        def send(_):
            with psycopg.connect(uri) as other:
                assert other.execute(submit, [Jsonb([concurrent])]).fetchone()[0]['accepted'] == [concurrent['id']]
                return other.execute("select submit_points('test',%s)", [Jsonb([event])]).fetchone()[0]

        with ThreadPoolExecutor(4) as pool:
            replies = list(pool.map(send, range(4)))
        assert all(r['accepted'] == [event['id']] for r in replies)
        assert db.execute("select sum(amount) from point_entry").fetchone()[0] == 3
        assert db.execute("select count(*) from awards").fetchone()[0] == 2
        db.execute("insert into mission_def values ('local',true,'game_right','daily',1,5)")
        points = "select submit_points('test',%s)"
        claim = dict(id=str(uuid.uuid4()), kind='mission', mission_id='local', at='now')
        bad = dict(event, id=str(uuid.uuid4()), at="invalid")
        denied = dict(event, id=str(uuid.uuid4()), amount=-1)
        for _ in range(2):
            result = db.execute(points, [Jsonb([claim, bad, denied])]).fetchone()[0]
            assert result['accepted'] == [claim['id']]
            assert result['retry'] == [{'id': bad['id'], 'reason': 'TEMPORARY_SERVER_ERROR'}]
            assert result['rejected'] == [{'id': denied['id'], 'reason': 'POLICY_DENIED'}]
        assert db.execute("select sum(amount) from point_entry").fetchone()[0] == 8
        assert db.execute("select count(*) from metromax_sync.point_receipt").fetchone()[0] == 2
        db.execute("create or replace function is_administrator() returns boolean language sql as 'select false'")
        try:
            db.execute("select * from admin_table_overview_v2()")
        except psycopg.errors.RaiseException as error:
            assert "not an administrator" in str(error)
        else:
            raise AssertionError("unauthorized catalog access")
        db.execute((HERE / 'admin_order_rollback.sql').read_text())
        print('PASS: v2, legacy mirror, isolated rollback, auth, concurrent retries and catalog ordering')


if __name__ == '__main__':
    with tempfile.TemporaryDirectory() as root:
        server = pgserver.get_server(Path(root))
        try:
            exercise(server.get_uri())
        finally:
            server.cleanup()

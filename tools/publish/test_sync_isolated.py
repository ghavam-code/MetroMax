"""Run directly with pgserver and psycopg. Always creates a disposable cluster, never takes a DSN."""
import json
import re
import sqlite3
import tempfile
import uuid
from concurrent.futures import ThreadPoolExecutor
from contextlib import closing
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
 if $2::text like 'deadbeef%' and current_setting('fixture.recovered', true) is distinct from 'yes' then raise exception 'private details'; end if;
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


def check_fallback(db, kind, good, broken):
    """Run real RPCs and model the 7f72023 single-item ifEmpty removal and v2 acknowledgements."""
    for legacy in (True, False):
        name = "submit_" + kind + ("" if legacy else "_v2")
        sql = f"select {name}('test',%s)"
        batch = [good, broken]
        queued = {item["id"] for item in batch}
        # Legacy rolls back the batch on an internal fault. For v2 exercise a
        # rejected envelope (P0001 / HTTP 400), then resend its members individually.
        request = batch if legacy else {"items": batch}
        try:
            db.execute(sql, [Jsonb(request)]).fetchone()
        except psycopg.Error as error:
            if legacy:
                assert error.sqlstate == "PT503"
            else:
                assert error.sqlstate == "P0001" and "bad_batch" in str(error)
        else:
            raise AssertionError("batch did not fail")
        for item in batch:
            try:
                reply = db.execute(sql, [Jsonb([item])]).fetchone()[0]
            except psycopg.Error as error:
                assert legacy and error.sqlstate == "PT503" and item == broken
                continue
            if legacy:
                queued.difference_update((reply["accepted"] + reply["refused"]) or [item["id"]])
            else:
                queued.difference_update(reply["accepted"])
                if item == broken:
                    assert reply["retry"] == [{"id": item["id"], "reason": "TEMPORARY_SERVER_ERROR"}]
        assert queued == {broken["id"]}


def check_legacy_limit(db, kind, good, broken):
    """Replay the 7f72023 drain loop against SQLite v1 and the legacy PostgreSQL RPC."""
    schema = HERE.parents[1] / "android/app/schemas/ir.metromax.data.outbox.OutboxDatabase/1.json"
    ddl = json.loads(schema.read_text())["database"]["entities"][0]["createSql"]
    # Frozen OutboxDao.next/failed/remove and SyncWorker.BATCH/MAX_ATTEMPTS from 7f72023.
    select = "SELECT * FROM outbox WHERE type = :type AND attempts < :maxAttempts ORDER BY created_at LIMIT :limit"
    fail = "UPDATE outbox SET attempts = attempts + 1, last_error = :error WHERE id IN (:ids)"
    remove = "DELETE FROM outbox WHERE id IN (:ids)"
    params = dict(type=kind, limit=50, maxAttempts=10)
    rpc = "select submit_rides('test',%s)" if kind == "ride" else "select submit_points('test',%s)"
    calls = []

    with closing(sqlite3.connect(":memory:")) as queue:
        queue.row_factory = sqlite3.Row
        queue.execute(ddl.replace("${TABLE_NAME}", "outbox"))

        def enqueue(item, created):
            queue.execute("insert into outbox values (?,?,?,?,0,null)",
                          (item["id"], kind, json.dumps(item), created))

        def send(rows):
            calls.append([row["id"] for row in rows])
            try:
                reply = db.execute(rpc, [Jsonb([json.loads(r["payload"]) for r in rows])]).fetchone()[0]
            except psycopg.Error as error:
                assert error.sqlstate == "PT503"
                return None
            assert reply["accepted"] == calls[-1] and not reply["refused"]
            return reply["accepted"] + reply["refused"]

        def drain():
            while batch := queue.execute(select, params).fetchall():
                ids = send(batch)
                if ids is not None:
                    if not ids:
                        return
                    queue.executemany(remove, [{"ids": key} for key in ids])
                elif len(batch) == 1:
                    queue.execute(fail, dict(ids=batch[0]["id"], error="503"))
                else:
                    for row in batch:
                        ids = send([row])
                        if ids is None:
                            queue.execute(fail, dict(ids=row["id"], error="503"))
                        else:
                            queue.executemany(remove, [{"ids": key} for key in ids or [row["id"]]])

        db.execute("set fixture.recovered = 'no'")
        enqueue(good, 1)
        enqueue(broken, 2)
        drain()
        key = broken["id"]
        assert calls == [[good["id"], key], [good["id"]]] + [[key]] * 10
        assert queue.execute("select attempts from outbox where id=?", (key,)).fetchone()[0] == 10

        db.execute("set fixture.recovered = 'yes'")
        calls.clear()
        drain()
        assert calls == []
        # A fresh control proves the endpoint is healthy. Never bypass next() for the parked item.
        control = dict(broken, id="deadbeef-" + str(uuid.uuid4())[9:])
        enqueue(control, 3)
        drain()
        assert calls == [[control["id"]]]
        assert [tuple(r) for r in queue.execute("select id,attempts,payload from outbox")] == [
            (key, 10, json.dumps(broken))
        ]
        # Exercise the actual upgrade and owner filter. A current login cannot prove legacy ownership.
        source = HERE.parents[1] / "android/app/src/main/java/ir/metromax/data/outbox/OutboxDatabase.kt"
        dao = source.read_text(encoding="utf-8")
        for sql in re.findall(r'db.execSQL\("(ALTER TABLE outbox [^"]+)"\)', dao):
            queue.execute(sql)
        current = re.search(r'@Query\("(SELECT \* FROM outbox WHERE owner=[^"]+)"\)', dao)[1]
        assert queue.execute("select owner from outbox").fetchone()[0] is None
        for owner in (1, 2):
            assert not queue.execute(current, dict(owner=owner, type=kind, now=1, limit=50)).fetchall()
        print(f"PASS {kind}: batch failed, 10 single failures, 0 automatic retries after recovery, "
              "fresh control accepted, original retained unassigned after migration")


def exercise(uri):
    with psycopg.connect(uri, autocommit=True) as db:
        schema = (HERE / "schema_v2.sql").read_text(encoding="utf-8")
        migration = (HERE / "sync_v2_migration.sql").read_text(encoding="utf-8")
        for kind in ("rides", "points"):
            start = migration.index(f"create or replace function public.submit_{kind}_v2(")
            grant = f"grant execute on function public.submit_{kind}(text, jsonb) to anon, authenticated;"
            assert schema.count(migration[start:migration.index(grant, start) + len(grant)]) == 1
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
        submit = "select submit_rides_v2('test',%s)"
        check_fallback(db, "rides", ride, broken)
        for changes, reason in [
            (dict(visits=[dict(station_id="bad", t="now")]), "INVALID_PAYLOAD"),
            (dict(visits=[dict(station_id=1, t="invalid")]), "INVALID_TIME"),
            (dict(started_at="invalid"), "INVALID_TIME"),
        ]:
            invalid = dict(ride, id=str(uuid.uuid4()), **changes)
            reply = db.execute(submit, [Jsonb([invalid])]).fetchone()[0]
            assert reply["rejected"] == [{"id": invalid["id"], "reason": reason}]
            assert not reply["retry"] and not reply["accepted"]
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
        points = "select submit_points_v2('test',%s)"
        db.execute("""create function fail_points() returns trigger language plpgsql as $$
            begin
                if new.source_id like 'quiz:deadbeef%' and current_setting('fixture.recovered', true) is distinct from 'yes' then
                    raise sqlstate '22P02' using message = 'internal conversion failed';
                end if;
                return new;
            end $$""")
        db.execute("create trigger fail_points before insert on point_entry for each row execute function fail_points()")
        failed = dict(event, id='deadbeef-0000-4000-8000-000000000002')
        check_fallback(db, "points", event, failed)
        claim = dict(id=str(uuid.uuid4()), kind='mission', mission_id='local', at='now')
        bad = dict(event, id=str(uuid.uuid4()), at="invalid")
        malformed = dict(event, id=str(uuid.uuid4()), amount="bad")
        denied = dict(event, id=str(uuid.uuid4()), amount=-1)
        for _ in range(2):
            result = db.execute(points, [Jsonb([claim, bad, malformed, denied, failed])]).fetchone()[0]
            assert result['accepted'] == [claim['id']]
            assert result['retry'] == [{'id': failed['id'], 'reason': 'TEMPORARY_SERVER_ERROR'}]
            assert result['rejected'] == [
                {'id': bad['id'], 'reason': 'INVALID_TIME'},
                {'id': malformed['id'], 'reason': 'INVALID_PAYLOAD'},
                {'id': denied['id'], 'reason': 'POLICY_DENIED'},
            ]
        assert db.execute("select sum(amount) from point_entry").fetchone()[0] == 8
        assert db.execute("select count(*) from metromax_sync.point_receipt").fetchone()[0] == 2
        db.execute("create or replace function is_administrator() returns boolean language sql as 'select false'")
        try:
            db.execute("select * from admin_table_overview_v2()")
        except psycopg.errors.RaiseException as error:
            assert "not an administrator" in str(error)
        else:
            raise AssertionError("unauthorized catalog access")
        check_legacy_limit(db, "ride", dict(ride, id=str(uuid.uuid4())), broken)
        check_legacy_limit(db, "points", dict(event, id=str(uuid.uuid4())), failed)
        db.execute((HERE / 'admin_order_rollback.sql').read_text())
        print('PASS: schema parity, legacy/v2 fallback, validation, internal faults, auth, concurrency and ordering')


if __name__ == '__main__':
    with tempfile.TemporaryDirectory() as root:
        server = pgserver.get_server(Path(root))
        try:
            exercise(server.get_uri())
        finally:
            server.cleanup()

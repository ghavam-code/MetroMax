"""Rehearse the role restrictions only on a temporary, verified catalog restore."""
import argparse
from pathlib import Path
from uuid import uuid4

import psycopg

import catalog_archive


def permissions(db):
    """Include inherited access, not just entries in the GRANT list."""
    return set(db.execute("""
        select r, c.relname, p from pg_class c
        cross join unnest(array['anon','authenticated']) r
        cross join unnest(array['SELECT','UPDATE','INSERT','DELETE','TRUNCATE','REFERENCES','TRIGGER']) p
        where c.relnamespace='public'::regnamespace and c.relkind in ('r','p')
        and has_table_privilege(r, c.oid, p)
    """).fetchall())


def check(db):
    """Require the migration to be repeatable and leave existing read paths intact."""
    from migrate_to_supabase import ddl
    from schema_map import APP_TABLES_SQL
    # Fresh DDL is tested in a savepoint on the disposable restore only.
    with db.transaction(force_rollback=True):
        db.execute("drop table public.phone_uploads cascade")
        for statement in ddl():
            db.execute(statement)
        db.execute(APP_TABLES_SQL)
        if any(p == "TRUNCATE" or t == "phone_uploads" and p == "INSERT" for _, t, p in permissions(db)):
            raise ValueError("Fresh schema grants unsafe")
    before = permissions(db)
    sql = Path(__file__).with_name("restrict_legacy.sql").read_text(encoding="utf8")
    db.execute(sql)
    after = permissions(db)
    db.execute(sql)
    if permissions(db) != after or after - before:
        raise ValueError("Non-idempotent migration or new grants")
    if any(p == "TRUNCATE" for _, _, p in after):
        raise ValueError("Unexpected client TRUNCATE access")
    for role, table, privilege in before - after:
        if privilege == "SELECT" and (role, table) != ("anon", "phone_uploads"):
            raise ValueError("Read regression")
        if table == "phone_uploads" and (privilege == "INSERT" or role == "authenticated" and privilege == "DELETE"):
            raise ValueError("Unexpected admin workflow change")
    print("Legacy role checks passed. Removed effective grants:", len(before - after))
    check_uploads(db)


def check_uploads(db):
    """Use synthetic identities on the disposable restore. Never exercise writes on the live service."""
    sql = Path(__file__).with_name("recording_access.sql").read_text(encoding="utf8")
    db.execute(sql)
    db.execute(sql)
    from recording_rollout import install_preflight
    install_preflight(db)
    from schema_map import APP_TABLES_SQL
    db.execute(APP_TABLES_SQL)
    db.execute(APP_TABLES_SQL)
    if any(t == "phone_uploads" and p == "INSERT" for _, t, p in permissions(db)):
        raise ValueError("Direct insert still granted")
    owner, other, guest = (uuid4().hex for _ in range(3))
    for token, level in [(owner, 1), (other, 1), (guest, 0)]:
        uid, = db.execute("""
            insert into public.app_user(device_id,token_hash,app_version,kyc_level)
            values (%s,public.app_token_hash(%s),171,%s) returning user_id
        """, (uuid4().hex, token, level)).fetchone()
        if token == owner:
            db.execute("delete from metromax_private.recording_owner")
            db.execute("insert into metromax_private.recording_owner(user_id) values (%s)", (uid,))
    filename = f"metromax-{uuid4()}.json"
    call = "select public.submit_recording(%s,'1.1.167',%s,%s::jsonb)"
    for role in ("anon", "authenticated"):
        db.execute(f"set local role {role}")
        for token in (owner, other, guest, uuid4().hex):
            if db.execute("select public.recording_allowed(%s)", (token,)).fetchone()[0] != (token == owner):
                raise ValueError("Wrong upload preflight decision")
        for token, reason in [(other, "42501"), (guest, "42501"), (uuid4().hex, "P0001")]:
            try:
                with db.transaction():
                    db.execute(call, (token, filename, '{}'))
            except psycopg.Error as error:
                if error.sqlstate != reason:
                    raise
            else:
                raise ValueError("Unexpected upload authorization")
        for name, body, expected in [(filename, '{}', True), (filename, '{}', True),
                                     (filename, '{"changed":1}', False), ("bad", '{}', False)]:
            if db.execute(call, (owner, name, body)).fetchone()[0] is not expected:
                raise ValueError("Incorrect upload acknowledgement")
        db.execute("reset role")
    if db.execute("select count(*) from public.phone_uploads where file_name=%s", (filename,)).fetchone()[0] != 1:
        raise ValueError("Duplicate recording")
    print("Both roles passed owner, guest, other account, rejected session and retry checks")
    from recording_rollout import deploy
    db.rollback()
    # Rehearse the full production transaction independently, using a local fixture.
    with db.transaction():
        db.execute("set transaction isolation level repeatable read")
        owner_id = db.execute("""
            insert into public.app_user(device_id,token_hash,app_version,kyc_level)
            values (%s,public.app_token_hash(%s),171,1) returning user_id
        """, (uuid4().hex, uuid4().hex)).fetchone()[0]
        if db.execute("select to_regclass('metromax_private.recording_owner')").fetchone()[0]:
            db.execute("delete from metromax_private.recording_owner")
            db.execute("insert into metromax_private.recording_owner(user_id) values (%s)", (owner_id,))
        deploy(db, owner_id, True, transaction_started=True)
        deploy(db, owner_id, True, transaction_started=True)
        print("Full transaction and repeat application passed")
        raise psycopg.Rollback()


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("archive", type=Path)
    parser.add_argument("--bin", type=Path, required=True)
    args = parser.parse_args()
    catalog_archive.BIN = args.bin.resolve(strict=True)
    catalog_archive.verify(args.archive.resolve(strict=True), local_check=check)

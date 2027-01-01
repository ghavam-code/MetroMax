"""Read-only by default. Supply the verified admin account number on stdin, never in arguments."""
import argparse
from pathlib import Path
import sys

from catalog_archive import checksum
from check_legacy_access import permissions
from online_db import connect
import json


def deploy(db, owner, apply, transaction_started=False):
    """Keep the caller's transaction open until every owner and role invariant has passed."""
    if not transaction_started:
        db.execute("set transaction isolation level repeatable read" + ("" if apply else ", read only"))
    db.execute("set local statement_timeout = '20s'")
    if not db.execute("""select exists(select from public.app_user where user_id=%s
            and status='active' and kyc_level>=1 and merged_into_id is null)""", (owner,)).fetchone()[0]:
        raise ValueError("Owner account not eligible")
    before = permissions(db)
    if db.execute("select to_regclass('metromax_private.recording_owner') is not null").fetchone()[0]:
        if db.execute("select user_id from metromax_private.recording_owner").fetchall() != [(owner,)]:
            raise ValueError("Owner conflict")
    print("Eligible owner. Client TRUNCATE grants:", sum(p == "TRUNCATE" for _, _, p in before))
    if not apply:
        return
    for name in ("restrict_legacy.sql", "recording_access.sql", "recording_preflight.sql"):
        db.execute(Path(__file__).with_name(name).read_text(encoding="utf8"))
    db.execute("""insert into metromax_private.recording_owner(user_id)
        values (%s) on conflict (singleton) do nothing""", (owner,))
    if db.execute("select user_id from metromax_private.recording_owner").fetchall() != [(owner,)]:
        raise ValueError("Unexpected owner")
    after = permissions(db)
    expected = {("authenticated", "phone_uploads", p) for p in ("SELECT", "DELETE")}
    if {row for row in after if row[1] == "phone_uploads"} != expected:
        raise ValueError("Unexpected upload privileges")
    if any(p == "TRUNCATE" for _, _, p in after) or after - before:
        raise ValueError("Unexpected role privileges")
    if any(p == "SELECT" and t != "phone_uploads" for _, t, p in before - after):
        raise ValueError("Read regression")
    if not db.execute("""select bool_and(has_function_privilege(r,
         'public.submit_recording(text,text,text,jsonb)','execute'))
         from unnest(array['anon','authenticated']) r""").fetchone()[0]:
        raise ValueError("RPC missing")
    db.execute("notify pgrst, 'reload schema'")


def review(db):
    """Report only release metadata and access flags, never account or recording contents."""
    db.execute("set transaction isolation level repeatable read, read only")
    for title, query in [
        ("client destructive grants", """select count(*) from pg_class c cross join
         unnest(array['anon','authenticated']) r where relnamespace='public'::regnamespace
         and relkind='r' and (has_table_privilege(r,c.oid,'truncate') or
         relname='phone_uploads' and has_table_privilege(r,c.oid,'insert'))"""),
        ("private schema usage", """select count(*) from pg_namespace n cross join
         unnest(array['anon','authenticated']) r where nspname in ('mm_ops','mm_reference','metromax_private')
         and has_schema_privilege(r,n.oid,'usage')"""),
        ("preflight", "select to_regprocedure('public.recording_allowed(text)') is not null"),
        ("network, minimum, digest, supplements", """select b.version,b.min_app_version,
         encode(sha256(b.data),'hex')=b.checksum_sha256,
         (select count(*) from mm_reference.offline_file where network=b.version)
         from public.reference_bundle b join public.data_version v on b.version=v.version where b.dataset='network_rows_v1' and v.dataset='network'"""),
        ("min versions", """select name,text_value,int_value from public.base_setting
         where name in ('min_version_Mandatory','min_version_Optional')"""),
        ("release", "select max(version_code) from public.app_release")
    ]:
        print(title, db.execute(query).fetchall(), flush=True)


def install_preflight(db):
    """Add only the read-only owner gate. Preserve every existing table and function."""
    db.execute(Path(__file__).with_name("recording_preflight.sql").read_text(encoding="utf8"))
    if db.execute("select public.recording_allowed(null)").fetchone()[0] is not False:
        raise ValueError("Missing session was accepted")
    db.execute("notify pgrst, 'reload schema'")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--apply-verified-archive", type=Path)
    parser.add_argument("--review", action="store_true")
    parser.add_argument("--preflight-only", action="store_true")
    args = parser.parse_args()
    if args.review:
        with connect() as db:
            review(db)
        return
    folder = args.apply_verified_archive
    if folder:
        receipt = json.loads((folder / "verified.json").read_text())
        manifest = folder / "archive.json"
        if (receipt["manifest"] != checksum(manifest) or
                json.loads(manifest.read_text())["sha256"] != checksum(folder / "catalog.dump")):
            raise ValueError("Archive mismatch")
    if args.preflight_only:
        if not folder:
            parser.error("Preflight installation requires a verified archive")
        with connect() as db:
            db.execute("set local lock_timeout='4s'")
            if db.execute("select to_regprocedure('public.recording_allowed(text)')").fetchone()[0]:
                raise ValueError("Already installed")
            install_preflight(db)
        print("Preflight committed")
        return
    owner = int(sys.stdin.readline())
    with connect() as db:
        deploy(db, owner, folder is not None)
    print("Committed" if folder else "Dry run only")


if __name__ == "__main__":
    try:
        main()
    except Exception as error:
        sys.exit("Rollout stopped: " + type(error).__name__)

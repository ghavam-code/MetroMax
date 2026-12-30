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
    for name in ("restrict_legacy.sql", "recording_access.sql"):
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


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--apply-verified-archive", type=Path)
    folder = parser.parse_args().apply_verified_archive
    if folder:
        receipt = json.loads((folder / "verified.json").read_text())
        manifest = folder / "archive.json"
        if (receipt["manifest"] != checksum(manifest) or
                json.loads(manifest.read_text())["sha256"] != checksum(folder / "catalog.dump")):
            raise ValueError("Archive mismatch")
    owner = int(sys.stdin.readline())
    with connect() as db:
        deploy(db, owner, folder is not None)
    print("Committed" if folder else "Dry run only")


if __name__ == "__main__":
    try:
        main()
    except Exception as error:
        sys.exit("Rollout stopped: " + type(error).__name__)

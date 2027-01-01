"""Publish only the verified mobile update setting. Never change mandatory or optional minima."""
from pathlib import Path
import argparse
import re
import sys

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parents[1] / "website/tools"))
import update_manifest as manifest

MIGRATION = HERE / "update_setting.sql"
VERSION = re.compile(r"[0-9]{1,3}\.[0-9]{1,3}\.[0-9]{1,3}")


def change(db, version, expected, rollback=False):
    """Compare and swap inside a transaction. The caller must validate the published binary first."""
    if not VERSION.fullmatch(version) or (expected != "missing" and not VERSION.fullmatch(expected)):
        raise ValueError("Invalid version")
    db.execute("set local lock_timeout = '4s'")
    db.execute("lock table public.base_setting in share row exclusive mode")
    row = db.execute("select text_value from public.base_setting where name=%s", (manifest.KEY,)).fetchone()
    if row == (version,):
        return "unchanged"
    if row != (None if expected == "missing" else (expected,)):
        raise ValueError("Setting changed since review")
    if row is None:
        if rollback:
            raise ValueError("Nothing to restore")
        db.execute("select set_config('metromax.verified_version',%s,true)", (version,))
        db.execute(MIGRATION.read_text(encoding="utf8"))
    else:
        def parts(v):
            return tuple(map(int, v.split(".")))
        if parts(expected) == parts(version) or rollback != (parts(expected) > parts(version)):
            raise ValueError("Wrong update direction")
        db.execute("update public.base_setting set text_value=%s, updated_at=now() where name=%s",
                   (version, manifest.KEY))
    if db.execute("select text_value from public.base_setting where name=%s", (manifest.KEY,)).fetchone() != (version,):
        raise ValueError("Verification failed")
    return "restored" if rollback else "updated"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--dry-run", action="store_true")
    mode.add_argument("--update-base-setting", action="store_true")
    mode.add_argument("--rollback", action="store_true", help="Restore prior setting only after prior manifest is served")
    parser.add_argument("--expected", required=True, help="Reviewed current version or missing")
    parser.add_argument("--apk", type=Path, required=True, help="Signed, hash-named APK as hosted")
    parser.add_argument("--backup-restored", action="store_true", help="Operator confirms successful independent restore")
    args = parser.parse_args()
    info = manifest.metadata(args.apk)
    print(manifest.KEY, args.expected, "->", info["version_name"])
    if not (args.update_base_setting or args.rollback):
        return
    if not args.backup_restored:
        parser.error("Backup and verified restore required")
    manifest.verify_public(info)
    from online_db import connect
    with connect() as db:
        result = change(db, info["version_name"], args.expected, args.rollback)
    print(result)


if __name__ == "__main__":
    main()

"""Verify a trusted catalog archive and rehearse the one-row update inside a rolled-back local transaction."""
import argparse
from pathlib import Path
import sys

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "publish"))
import catalog_archive
import update_release


def rehearsal(db):
    key = update_release.manifest.KEY
    def settings():
        return db.execute("select * from public.base_setting order by setting_id").fetchall()
    before = settings()
    prior = db.execute("select text_value from public.base_setting where name=%s", (key,)).fetchall()
    print("setting", "absent" if not prior else "present", "rows", len(prior))
    for fn in ("chat_send", "chat_messages"):
        code = db.execute("select pg_get_functiondef(oid) from pg_proc where pronamespace='public'::regnamespace and proname=%s", (fn,)).fetchall()
        print(fn, "overloads", len(code), "expiry markers", [any(s in row[0].lower() for s in
              ("expires_at", "train_window", "tt_trip", "timetable_trip", "room_active")) for row in code])
    db.execute("savepoint update_preview")
    if not prior or prior == [("1.1.178",)]:
        expected = prior[0][0] if prior else "missing"
        update_release.change(db, "1.1.178", expected)
        if update_release.change(db, "1.1.178", "1.1.178") != "unchanged":
            raise ValueError("update not idempotent")
    else:
        raise ValueError("unexpected prior version, review separately")
    db.execute("rollback to update_preview")
    if before != settings():
        raise ValueError("rollback changed settings")
    print("PASSED local preview and rollback")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("archive", type=Path)
    parser.add_argument("--bin", required=True, type=Path)
    args = parser.parse_args()
    catalog_archive.BIN = args.bin.resolve(strict=True)
    catalog_archive.verify(args.archive.resolve(strict=True), local_check=rehearsal)

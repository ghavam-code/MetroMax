"""Replaces the stored contents of ONE row of phone_uploads with the contents of a local JSON file (for example a recording
whose wrong taps were removed). Only that row changes; the file name, owner phone and time stay. The row's old contents are
printed as counts first, and nothing happens without --yes.

    set SUPABASE_PASSWORD=...
    python tools/publish/replace_upload.py --id 4 --file data/review/<file>.json            # shows the change, does nothing
    python tools/publish/replace_upload.py --id 4 --file data/review/<file>.json --yes      # does it
"""
import argparse
import json
import sys
from pathlib import Path

from online_db import connect


def counts(doc: dict) -> str:
    sessions = doc.get("sessions", [])
    return f"{len(sessions)} session(s), {sum(len(s.get('scans', [])) for s in sessions)} scans, {sum(len(s.get('marks', [])) for s in sessions)} marks"


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--id", type=int, required=True, help="upload_id of the row")
    parser.add_argument("--file", type=Path, required=True)
    parser.add_argument("--yes", action="store_true")
    args = parser.parse_args()
    new = json.loads(args.file.read_text(encoding="utf-8"))
    with connect() as conn, conn.cursor() as cur:
        cur.execute("select file_name, contents from public.phone_uploads where upload_id = %s", (args.id,))
        row = cur.fetchone()
        if row is None:
            print(f"no row with upload_id {args.id}")
            return 1
        name, old = row
        print(f"row {args.id} ({name}): now {counts(old)}  ->  after {counts(new)}")
        if not args.yes:
            print("re-run with --yes to replace it")
            return 0
        cur.execute("update public.phone_uploads set contents = %s::jsonb where upload_id = %s", (json.dumps(new, ensure_ascii=False), args.id))
        conn.commit()
        cur.execute("select contents from public.phone_uploads where upload_id = %s", (args.id,))
        print("stored now:", counts(cur.fetchone()[0]))
    return 0


if __name__ == "__main__":
    sys.exit(main())

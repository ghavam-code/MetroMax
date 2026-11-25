"""Downloads the files the admin app uploaded (table phone_uploads) into data/incoming, where `python -m metro_tools update`
imports them like files pulled from a phone. Online rows are never changed or deleted: they stay as the raw backup.
A file that already sits in data/incoming or data/processed is skipped, so running it twice is harmless.

    set SUPABASE_PASSWORD=...
    python tools/publish/pull_online.py            # lists what would be downloaded
    python tools/publish/pull_online.py --yes      # downloads into data/incoming (the next `update` imports them)
    python tools/publish/pull_online.py --yes --dest data/review   # keeps them apart to look at first: nothing imports them
"""
import json
import sys
from pathlib import Path

from online_db import connect

DATA = Path(__file__).resolve().parents[2] / "data"
INCOMING = DATA / "incoming"
PROCESSED = DATA / "processed"


def main():
    write = "--yes" in sys.argv
    dest = Path(sys.argv[sys.argv.index("--dest") + 1]).resolve() if "--dest" in sys.argv else INCOMING
    dest.mkdir(parents=True, exist_ok=True)
    with connect() as conn, conn.cursor() as cur:
        cur.execute("select upload_id, file_name, contents from public.phone_uploads order by upload_id")
        rows = cur.fetchall()
    new = 0
    for upload_id, file_name, contents in rows:
        safe = Path(file_name).name   # never a path from the database
        if not safe.endswith(".json") or (dest / safe).exists() or (INCOMING / safe).exists() or (PROCESSED / safe).exists():
            print(f"skip   {upload_id}  {safe}")
            continue
        sessions = len(contents.get("sessions", []))
        scans = sum(len(s.get("scans", [])) for s in contents.get("sessions", []))
        print(f"{'write' if write else 'would write'}  {upload_id}  {safe}  sessions={sessions} scans={scans}")
        if write:
            (dest / safe).write_text(json.dumps(contents, ensure_ascii=False), encoding="utf-8")
        new += 1
    print(f"{new} file(s) {'written to' if write else 'ready for'} {dest}")


if __name__ == "__main__":
    main()

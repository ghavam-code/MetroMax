"""Read-only summary of what the phones uploaded (table phone_uploads): per file and per session the mode, time range,
number of scans, marks (arrived/confirm) and events. Nothing is changed or printed beyond counts and names.

    set SUPABASE_PASSWORD=...
    python tools/publish/inspect_uploads.py
"""
import datetime as dt
import json

from online_db import connect

TEHRAN = dt.timezone(dt.timedelta(hours=3, minutes=30))


def when(ms):
    return dt.datetime.fromtimestamp(ms / 1000, TEHRAN).strftime("%H:%M:%S") if ms else "-"


def main():
    with connect() as conn, conn.cursor() as cur:
        cur.execute("select upload_id, file_name, contents from public.phone_uploads order by upload_id")
        for upload_id, name, doc in cur.fetchall():
            print(f"== upload {upload_id}  {name}  keys={sorted(doc)}")
            for s in doc.get("sessions", []):
                scans = s.get("scans", [])
                marks = s.get("marks", [])
                events = s.get("events", [])
                times = [x.get("t") for x in scans if x.get("t")]
                print(f"   session {s.get('id', '')[:8]} mode={s.get('mode')} {when(s.get('startedAt'))}-{when(s.get('endedAt'))} "
                      f"scans={len(scans)} ({when(min(times)) if times else '-'}..{when(max(times)) if times else '-'}) "
                      f"marks={len(marks)} events={len(events)}")
                for m in marks:
                    print(f"      mark {when(m.get('t'))} {m.get('kind')} station={m.get('stationId')} {m.get('stationName', '')}")


main()

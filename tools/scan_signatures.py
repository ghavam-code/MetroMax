"""For a recording, shows each scan's serving cells (the cells the phone is registered on) between two clock times, and
whether they match the cells heard at a REFERENCE station - to find scans labelled with the new station while the train still
sat at the previous one. Read-only.

    python tools/scan_signatures.py <file> --from 17:55:00 --to 17:58:00 --ref 113 --own 114
    (--ref = the station the scans may wrongly look like, --own = the station they should belong to)

A scan "looks like" a station when its serving cells are the same set as that station's own scans (the scans taken
between the person's first and last tap there, from the marks of the whole recording).
"""
import argparse
import datetime as dt
import json
import sqlite3
import sys
from pathlib import Path

from metro_tools import paths

TEHRAN = dt.timezone(dt.timedelta(hours=3, minutes=30))


def clock(ms: int) -> str:
    return dt.datetime.fromtimestamp(ms / 1000, TEHRAN).strftime("%H:%M:%S")


def seconds_of(text: str) -> int:
    parts = [int(x) for x in text.split(":")]
    return parts[0] * 3600 + parts[1] * 60 + (parts[2] if len(parts) > 2 else 0)


def serving(scan: dict) -> frozenset:
    """The serving cells of a scan as (slot, cid) pairs."""
    return frozenset((c["slot"], c.get("cid")) for c in scan["cells"] if c.get("reg") and c.get("cid"))


def tehran_second(ms: int) -> int:
    t = dt.datetime.fromtimestamp(ms / 1000, TEHRAN)
    return t.hour * 3600 + t.minute * 60 + t.second


def own_signatures(session: dict, station: int) -> dict[frozenset, int]:
    """How often each serving-cell set was seen in the scans taken while the person was tapping [station]."""
    taps = [m["t"] for m in session["marks"] if m["station_id"] == station]
    counts: dict[frozenset, int] = {}
    if not taps:
        return counts
    # Visits: taps of the station close together; the scans between the first and the last tap of each.
    taps.sort()
    start = prev = taps[0]
    spans = []
    for t in taps[1:]:
        if t - prev > 180_000:
            spans.append((start, prev)); start = t
        prev = t
    spans.append((start, prev))
    for s in session["scans"]:
        if any(a - 3_000 <= s["t"] <= b + 3_000 for a, b in spans):
            counts[serving(s)] = counts.get(serving(s), 0) + 1
    return counts


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("file", type=Path)
    parser.add_argument("--from", dest="start", required=True)
    parser.add_argument("--to", dest="end", required=True)
    parser.add_argument("--ref", type=int, required=True, help="the previous station id")
    parser.add_argument("--own", type=int, required=True, help="the station the scans belong to")
    args = parser.parse_args()
    doc = json.loads(args.file.read_text(encoding="utf-8"))
    session = max(doc["sessions"], key=lambda s: len(s["scans"]))
    with sqlite3.connect(paths.MASTER_DB) as conn:
        names = dict(conn.execute("SELECT id, name_fa FROM station"))
    ref_sig, own_sig = own_signatures(session, args.ref), own_signatures(session, args.own)
    print(f"{names.get(args.ref)}: serving-cell sets seen at its taps: {len(ref_sig)}   {names.get(args.own)}: {len(own_sig)}")
    lo, hi = seconds_of(args.start), seconds_of(args.end)
    for s in session["scans"]:
        sec = tehran_second(s["t"])
        if not lo <= sec <= hi:
            continue
        sig = serving(s)
        like_ref, like_own = sig in ref_sig, sig in own_sig
        verdict = "LIKE-REF" if like_ref and not like_own else "LIKE-OWN" if like_own and not like_ref else "BOTH" if like_ref else "neither"
        cells = " ".join(f"{slot}:{cid}" for slot, cid in sorted(sig, key=lambda x: (x[0], x[1])))
        print(f"{clock(s['t'])} t={s['t']} est={s.get('est_station_id')} p={round(s.get('est_p') or 0, 2)} {verdict:<9} {cells}")
    return 0


if __name__ == "__main__":
    sys.exit(main())

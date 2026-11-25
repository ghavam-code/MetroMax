"""Finds scans that were tapped for a station while the phone still heard the PREVIOUS station, and writes a PROPOSAL (never
the original, never the master database):

  <file>.wrong-candidates.json   every flagged scan in full (t, Tehran time, serving cells, the app's own estimate, why)
  <file>.cleaned-proposal.json   the recording with only those scans taken out

A rule is: in the time range [from, to] a scan is flagged when its serving cells (the cells the phone is registered on, per
SIM slot) are exactly one of the serving-cell sets seen at the taps of the reference station - "this is still the previous
station". Marks (the taps) are kept as they are.

    python tools/flag_wrong_scans.py <file> --rule 114:113:17:55:50:17:57:40 --rule 119:118:18:17:20:18:25:00
    rule = own_station_id : previous_station_id : from(HH:MM:SS) : to(HH:MM:SS), Tehran time
"""
import argparse
import copy
import datetime as dt
import json
import sqlite3
import sys
from pathlib import Path

from metro_tools import paths

TEHRAN = dt.timezone(dt.timedelta(hours=3, minutes=30))
VISIT_GAP_MS = 180_000


def clock(ms: int) -> str:
    return dt.datetime.fromtimestamp(ms / 1000, TEHRAN).strftime("%H:%M:%S")


def second_of_day(ms: int) -> int:
    t = dt.datetime.fromtimestamp(ms / 1000, TEHRAN)
    return t.hour * 3600 + t.minute * 60 + t.second


def to_seconds(text: str) -> int:
    h, m, s = (int(x) for x in text.split(":"))
    return h * 3600 + m * 60 + s


def serving(scan: dict) -> frozenset:
    return frozenset((c["slot"], c.get("cid")) for c in scan["cells"] if c.get("reg") and c.get("cid"))


def tap_spans(marks: list[dict], station: int) -> list[tuple[int, int]]:
    taps = sorted(m["t"] for m in marks if m["station_id"] == station)
    spans: list[tuple[int, int]] = []
    for t in taps:
        if spans and t - spans[-1][1] < VISIT_GAP_MS:
            spans[-1] = (spans[-1][0], t)
        else:
            spans.append((t, t))
    return spans


def reference_sets(session: dict, station: int, before_ms: int) -> set[frozenset]:
    """The serving-cell sets of the scans taken at the reference station's last visit before [before_ms]."""
    spans = [s for s in tap_spans(session["marks"], station) if s[0] < before_ms]
    if not spans:
        return set()
    first, last = spans[-1]
    return {serving(s) for s in session["scans"] if first - 3_000 <= s["t"] <= last + 3_000}


def flag(session: dict, own: int, ref: int, start: str, end: str) -> list[dict]:
    lo, hi = to_seconds(start), to_seconds(end)
    in_range = [s for s in session["scans"] if lo <= second_of_day(s["t"]) <= hi]
    if not in_range:
        return []
    ref_sets = reference_sets(session, ref, in_range[0]["t"])
    flagged = []
    for s in in_range:
        if serving(s) in ref_sets:
            flagged.append({"scan": s, "own": own, "ref": ref})
    return flagged


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("file", type=Path)
    parser.add_argument("--rule", action="append", required=True, help="own:previous:HH:MM:SS:HH:MM:SS")
    args = parser.parse_args()
    doc = json.loads(args.file.read_text(encoding="utf-8"))
    session = max(doc["sessions"], key=lambda s: len(s["scans"]))
    with sqlite3.connect(paths.MASTER_DB) as conn:
        names = dict(conn.execute("SELECT id, name_fa FROM station"))

    candidates, drop = [], set()
    for rule in args.rule:
        own, ref, *times = rule.split(":")
        start, end = ":".join(times[:3]), ":".join(times[3:])
        found = flag(session, int(own), int(ref), start, end)
        print(f"rule {names.get(int(own))} (after {names.get(int(ref))}) {start}-{end}: {len(found)} scans")
        for f in found:
            s = f["scan"]
            drop.add(s["t"])
            candidates.append({
                "t": s["t"], "time": clock(s["t"]), "labelled_station_id": f["own"], "labelled_station": names.get(f["own"]),
                "looks_like_station_id": f["ref"], "looks_like_station": names.get(f["ref"]),
                "why": "its serving cells are exactly those heard at the previous station",
                "app_estimate_station_id": s.get("est_station_id"), "app_estimate_station": names.get(s.get("est_station_id")),
                "app_estimate_p": s.get("est_p"), "scan": s,
            })
    candidates.sort(key=lambda c: c["t"])
    base = args.file.with_suffix("")
    base.with_suffix(".wrong-candidates.json").write_text(json.dumps(candidates, ensure_ascii=False, indent=2), encoding="utf-8")
    cleaned = copy.deepcopy(doc)
    for s in cleaned["sessions"]:
        if s["id"] == session["id"]:
            s["scans"] = [x for x in s["scans"] if x["t"] not in drop]
    base.with_suffix(".cleaned-proposal.json").write_text(json.dumps(cleaned, ensure_ascii=False), encoding="utf-8")
    print(f"flagged {len(candidates)} of {len(session['scans'])} scans; {len(session['scans']) - len(drop)} remain in the proposal")
    for c in candidates:
        print(f"  {c['time']}  t={c['t']}  {c['labelled_station']}  (looks like {c['looks_like_station']})  app estimate: {c['app_estimate_station']} {round(c['app_estimate_p'] or 0, 2)}")
    return 0


if __name__ == "__main__":
    sys.exit(main())

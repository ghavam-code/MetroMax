"""Tries a change to the marks (taps) of a recording and shows what the labeling step WOULD label, without writing anything.

The labeling step gives each tap the scans around it (up to 30 s before and after) that still hear the cell the phone was on
at the tap; those scans become that station's data. So an early tap (the next station tapped while the train still stands at
the previous one) puts the previous station's scans under the next station's name. This tool replays the real labeling code on
the recording, once with the marks as recorded and once with some taps removed, and lists the difference.

    python tools/simulate_labels.py <file> --keep-last 114:5:17:54:00:18:00:00 --keep-last 119:5:18:15:00:18:22:00 \\
        --wrong data/review/<file>.wrong-candidates.json
    --keep-last = station:N:from:to  -> among the taps of that station between those Tehran times keep only the last N
"""
import argparse
import datetime as dt
import json
import sqlite3
import sys
from collections import Counter, defaultdict
from pathlib import Path

from metro_tools import paths
from metro_tools.config import LABELING
from metro_tools.graph import MetroGraph
from metro_tools.labeling import LabelStats, Scan, label_session, load_known_cells

TEHRAN = dt.timezone(dt.timedelta(hours=3, minutes=30))


def second_of_day(ms: int) -> int:
    t = dt.datetime.fromtimestamp(ms / 1000, TEHRAN)
    return t.hour * 3600 + t.minute * 60 + t.second


def to_seconds(text: str) -> int:
    h, m, s = (int(x) for x in text.split(":"))
    return h * 3600 + m * 60 + s


def clock(ms: int) -> str:
    return dt.datetime.fromtimestamp(ms / 1000, TEHRAN).strftime("%H:%M:%S")


def keep_last(marks: list[dict], station: int, n: int, start: str, end: str) -> list[dict]:
    """[marks] without all but the last [n] taps of [station] between the two times."""
    lo, hi = to_seconds(start), to_seconds(end)
    taps = sorted((m for m in marks if m["station_id"] == station and lo <= second_of_day(m["t"]) <= hi), key=lambda m: m["t"])
    dropped = {id(m) for m in taps[:-n]} if n else {id(m) for m in taps}
    return [m for m in marks if id(m) not in dropped]


def run_labels(session: dict, marks: list[dict], graph, known) -> dict[int, tuple]:
    scans = [Scan(id=i, t=s["t"], motion=s["motion"],
                  serving=[(c["mcc"], c["mnc"], c["rat"], c["cid"]) for c in s["cells"] if c.get("reg") and c.get("cid")])
             for i, s in enumerate(session["scans"])]
    tuples = [(m["t"], m["station_id"], m["kind"], m.get("line_id")) for m in marks]
    return label_session(scans, tuples, graph, known, LABELING, LabelStats())


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("file", type=Path)
    parser.add_argument("--keep-last", action="append", default=[], help="station:N:HH:MM:SS:HH:MM:SS")
    parser.add_argument("--wrong", type=Path, help="the wrong-candidates file, to count how many of those scans stay labelled")
    parser.add_argument("--write", type=Path, help="also write the recording with the removed taps taken out (all scans kept)")
    args = parser.parse_args()
    doc = json.loads(args.file.read_text(encoding="utf-8"))
    session = max(doc["sessions"], key=lambda s: len(s["scans"]))
    with sqlite3.connect(paths.MASTER_DB) as conn:
        names = dict(conn.execute("SELECT id, name_fa FROM station"))
        graph = MetroGraph.load(conn)
        known = load_known_cells(conn)

    marks = session["marks"]
    changed = marks
    for rule in args.keep_last:
        station, n, *times = rule.split(":")
        changed = keep_last(changed, int(station), int(n), ":".join(times[:3]), ":".join(times[3:]))
        print(f"{names.get(int(station))}: taps {sum(1 for m in marks if m['station_id'] == int(station))} -> "
              f"{sum(1 for m in changed if m['station_id'] == int(station))} (kept the last {n} between {':'.join(times[:3])} and {':'.join(times[3:])})")
    before, after = run_labels(session, marks, graph, known), run_labels(session, changed, graph, known)
    if args.write:
        import copy
        trimmed = copy.deepcopy(doc)
        for s in trimmed["sessions"]:
            if s["id"] == session["id"]:
                keep = {(m["t"], m["station_id"], m["kind"]) for m in changed}
                s["marks"] = [m for m in s["marks"] if (m["t"], m["station_id"], m["kind"]) in keep]
        args.write.write_text(json.dumps(trimmed, ensure_ascii=False), encoding="utf-8")
        print(f"written: {args.write} ({len(session['marks'])} -> {len(changed)} taps, all {len(session['scans'])} scans kept)")

    def per_station(labels: dict[int, tuple]) -> dict[int, list[int]]:
        out: dict[int, list[int]] = defaultdict(list)
        for i, (station, *_rest) in labels.items():
            out[station].append(session["scans"][i]["t"])
        return out

    a, b = per_station(before), per_station(after)
    print(f"\nlabelled scans: {len(before)} as recorded -> {len(after)} with the change")
    for station in sorted(set(a) | set(b), key=lambda s: min(a.get(s, b.get(s))) if (a.get(s) or b.get(s)) else 0):
        if len(a.get(station, [])) != len(b.get(station, [])):
            rng = lambda ts: f"{clock(min(ts))}-{clock(max(ts))}" if ts else "-"
            print(f"  {names.get(station):<22} {len(a.get(station, [])):>3} -> {len(b.get(station, [])):>3}   {rng(a.get(station, []))}  ->  {rng(b.get(station, []))}")

    if args.wrong:
        wrong = json.loads(args.wrong.read_text(encoding="utf-8"))
        index = {s["t"]: i for i, s in enumerate(session["scans"])}
        still_before = sum(1 for w in wrong if index[w["t"]] in before and before[index[w["t"]]][0] == w["labelled_station_id"])
        still_after = sum(1 for w in wrong if index[w["t"]] in after and after[index[w["t"]]][0] == w["labelled_station_id"])
        print(f"\nof the {len(wrong)} scans found wrong: labelled with the wrong station {still_before} times as recorded, {still_after} times with the change")
        left = [w for w in wrong if index[w["t"]] in after and after[index[w["t"]]][0] == w["labelled_station_id"]]
        for w in left:
            print(f"   still wrong: {w['time']}  labelled {w['labelled_station']} (looks like {w['looks_like_station']})")
    return 0


if __name__ == "__main__":
    sys.exit(main())

"""A readable summary of one exported recording, to check it BEFORE it is imported (read-only, changes nothing).

For every session: its time span, and the marks grouped by station (when the person arrived there, how many times they
tapped, how many scans heard each station) in the order they happened, with the suspicious places flagged:
a station that is not on the line that was selected in the app for that mark, a jump of more than a few stations, a change of
direction, a very long stay, stations of --line never marked, and gaps in the scans.

    python tools/review_recording.py data/review/metromax-417102ab-20261117-183248.json
    python tools/review_recording.py <file> --line tehran-6     # the line to check the "never marked" list against
The summary is also written next to the file as <name>.summary.txt.
"""
import argparse
import datetime as dt
import json
import sqlite3
import sys
from pathlib import Path

from metro_tools import paths

TEHRAN = dt.timezone(dt.timedelta(hours=3, minutes=30))
MAX_JUMP = 3                  # stations skipped between two marks before it is flagged
LONG_STAY_S = 240
SCAN_GAP_S = 20               # scans are every 3 s: a gap this long means the phone stopped scanning


def clock(ms: int) -> str:
    return dt.datetime.fromtimestamp(ms / 1000, TEHRAN).strftime("%H:%M:%S")


def line_order(conn: sqlite3.Connection, line_id: str) -> list[int]:
    """Station ids of the line's longest route, in order."""
    rows = conn.execute(
        "SELECT rs.route_id, rs.station_id FROM route_stop rs JOIN route r ON r.id = rs.route_id "
        "WHERE r.line_id = ? ORDER BY rs.route_id, rs.seq", (line_id,)).fetchall()
    routes: dict[str, list[int]] = {}
    for route_id, station in rows:
        routes.setdefault(route_id, []).append(station)
    return max(routes.values(), key=len) if routes else []


def stations_by_line(conn: sqlite3.Connection) -> dict[str, set[int]]:
    result: dict[str, set[int]] = {}
    for line_id, station in conn.execute(
        "SELECT r.line_id, rs.station_id FROM route_stop rs JOIN route r ON r.id = rs.route_id"):
        result.setdefault(line_id, set()).add(station)
    return result


def groups(marks: list[dict]) -> list[dict]:
    """Consecutive marks of the same station (within 3 minutes) become one visit; [line] is the line selected in the app."""
    visits: list[dict] = []
    for m in sorted(marks, key=lambda m: m["t"]):
        if visits and visits[-1]["station"] == m["station_id"] and m["t"] - visits[-1]["last"] < 180_000:
            visits[-1]["last"] = m["t"]
            visits[-1]["taps"] += 1
        else:
            visits.append({"station": m["station_id"], "first": m["t"], "last": m["t"], "taps": 1, "line": m.get("line_id")})
    return visits


def summarise(doc: dict, names: dict[int, str], order: list[int], line_id: str, on_line: dict[str, set[int]],
              orders: dict[str, list[int]]) -> list[str]:
    out = []
    index = {s: i for i, s in enumerate(order)}
    for session in doc["sessions"]:
        scans = session["scans"]
        times = [s["t"] for s in scans]
        out.append(f"== session {session['id'][:8]} ({session['mode']}): {clock(session['started_at'])} to {clock(session.get('ended_at') or times[-1])}, "
                   f"{len(scans)} scans, {len(session['marks'])} marks")
        gaps = [(a, b) for a, b in zip(times, times[1:]) if b - a > SCAN_GAP_S * 1000]
        for a, b in gaps:
            out.append(f"   ! no scans for {(b - a) // 1000} s ({clock(a)} to {clock(b)})")
        visits = groups(session["marks"])
        previous = None
        direction = 0
        for v in visits:
            name = names.get(v["station"], f"#{v['station']}")
            flags = []
            selected = v["line"]
            if selected and v["station"] not in on_line.get(selected, set()):
                flags.append(f"WRONG LINE: {name} is not on {selected}, which was selected")
            if previous is not None and previous["line"] == selected and selected in on_line:
                pos = {s: i for i, s in enumerate(orders[selected])}
                if v["station"] in pos and previous["station"] in pos:
                    step = pos[v["station"]] - pos[previous["station"]]
                    if step == 0:
                        flags.append("same station again")
                    elif abs(step) > MAX_JUMP:
                        flags.append(f"jump of {abs(step)} stations")
                    elif direction and (step > 0) != (direction > 0):
                        flags.append("CHANGE OF DIRECTION")
                    if step:
                        direction = 1 if step > 0 else -1
            stay = (v["last"] - v["first"]) // 1000
            if stay > LONG_STAY_S:
                flags.append(f"long stay {stay} s")
            out.append(f"   {clock(v['first'])}-{clock(v['last'])}  {name:<24} {selected or '-':<10} taps {v['taps']:>2}" + (f"   <-- {'; '.join(flags)}" if flags else ""))
            previous = v
        marked = {v["station"] for v in visits}
        missing = [names.get(s, str(s)) for s in order if s not in marked]
        if missing:
            out.append(f"   stations of {line_id} never marked: {', '.join(missing)}")
    return out


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("file", type=Path)
    parser.add_argument("--line", default="tehran-6")
    args = parser.parse_args()
    doc = json.loads(args.file.read_text(encoding="utf-8"))
    with sqlite3.connect(paths.MASTER_DB) as conn:
        names = dict(conn.execute("SELECT id, name_fa FROM station"))
        order = line_order(conn, args.line)
        on_line = stations_by_line(conn)
        orders = {line: line_order(conn, line) for line in on_line}
    lines = summarise(doc, names, order, args.line, on_line, orders)
    text = "\n".join(lines) + "\n"
    args.file.with_suffix(".summary.txt").write_text(text, encoding="utf-8")
    sys.stdout.buffer.write(text.encode("utf-8"))
    return 0


if __name__ == "__main__":
    sys.exit(main())

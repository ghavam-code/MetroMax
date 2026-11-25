"""Cuts one time window out of an exported recording and writes it, record by record, to its own JSON file (read-only: the
export and the master database are not touched).

Every time is given twice: as the app stores it ("t", epoch milliseconds) and as Tehran clock time ("time", HH:MM:SS).
Marks and visits carry the station name, the line and the direction (the route "to ..." the person was riding), found from
the order of the stations on the line; every scan carries the cells it heard and the station last marked before it.

    python tools/extract_window.py data/review/<file>.json --from 17:55 --to 18:19
    python tools/extract_window.py <file> --from 17:55 --to 18:19 --out data/review/part.json
"""
import argparse
import datetime as dt
import json
import sqlite3
import sys
from pathlib import Path

from metro_tools import paths

TEHRAN = dt.timezone(dt.timedelta(hours=3, minutes=30))
VISIT_GAP_MS = 180_000


def tehran(ms: int) -> str:
    return dt.datetime.fromtimestamp(ms / 1000, TEHRAN).strftime("%H:%M:%S")


def both(ms: int | None) -> dict | None:
    return None if ms is None else {"t": ms, "time": tehran(ms)}


def window_ms(day_ms: int, start: str, end: str) -> tuple[int, int]:
    """[start, end] as epoch milliseconds on the day of [day_ms] (Tehran time); the end minute is included."""
    day = dt.datetime.fromtimestamp(day_ms / 1000, TEHRAN).date()
    def at(text: str, plus_s: int = 0) -> int:
        h, m = (int(x) for x in text.split(":")[:2])
        return int(dt.datetime(day.year, day.month, day.day, h, m, tzinfo=TEHRAN).timestamp() * 1000) + plus_s * 1000
    return at(start), at(end, 59) + 999


class Network:
    """Names and the order of stations on each direction of each line, from the master database."""

    def __init__(self, conn: sqlite3.Connection):
        self.station = dict(conn.execute("SELECT id, name_fa FROM station"))
        self.line = dict(conn.execute("SELECT id, name_fa FROM line"))
        self.routes: dict[str, list[tuple[str, str, dict[int, int]]]] = {}
        order: dict[str, list[int]] = {}
        for route_id, station in conn.execute("SELECT route_id, station_id FROM route_stop ORDER BY route_id, seq"):
            order.setdefault(route_id, []).append(station)
        for route_id, line_id, name in conn.execute("SELECT id, line_id, name_fa FROM route"):
            stations = order.get(route_id, [])
            self.routes.setdefault(line_id, []).append((route_id, name, {s: i for i, s in enumerate(stations)}))

    def direction(self, line_id: str | None, station: int, neighbour: int | None, neighbour_is_next: bool) -> str | None:
        """The route name ("to X") whose station order goes from the earlier to the later of the two stations."""
        if not line_id or neighbour is None:
            return None
        for _, name, position in self.routes.get(line_id, []):
            if station in position and neighbour in position:
                forward = position[neighbour] > position[station] if neighbour_is_next else position[neighbour] < position[station]
                if forward:
                    return name
        return None


def visits_of(marks: list[dict]) -> list[dict]:
    visits: list[dict] = []
    for m in sorted(marks, key=lambda m: m["t"]):
        if visits and visits[-1]["station_id"] == m["station_id"] and m["t"] - visits[-1]["last_t"] < VISIT_GAP_MS:
            visits[-1]["last_t"] = m["t"]
            visits[-1]["taps"] += 1
        else:
            visits.append({"station_id": m["station_id"], "line_id": m.get("line_id"), "first_t": m["t"], "last_t": m["t"], "taps": 1})
    return visits


def extract(doc: dict, start: str, end: str, net: Network, source: str) -> dict:
    session = max(doc["sessions"], key=lambda s: len(s["scans"]))
    lo, hi = window_ms(session["scans"][0]["t"], start, end)
    marks = [m for m in session["marks"] if lo <= m["t"] <= hi]
    visits = visits_of(marks)
    for i, v in enumerate(visits):
        before = visits[i - 1] if i else None
        after = visits[i + 1] if i + 1 < len(visits) else None
        # Direction from the stations before or after: where the person came from or went next on the same line.
        v["direction"] = (net.direction(v["line_id"], v["station_id"], before["station_id"], False) if before and before["line_id"] == v["line_id"] else None) \
            or (net.direction(v["line_id"], v["station_id"], after["station_id"], True) if after and after["line_id"] == v["line_id"] else None)
    direction_of = {(v["station_id"], v["first_t"]): v["direction"] for v in visits}

    def visit_at(t: int) -> dict | None:
        current = None
        for v in visits:
            if v["first_t"] <= t:
                current = v
        return current

    def mark_record(m: dict) -> dict:
        v = next((x for x in visits if x["station_id"] == m["station_id"] and x["first_t"] <= m["t"] <= x["last_t"]), None)
        return {**both(m["t"]), "kind": m["kind"], "station_id": m["station_id"], "station_name": net.station.get(m["station_id"]),
                "line_id": m.get("line_id"), "line_name": net.line.get(m.get("line_id") or ""),
                "direction": v["direction"] if v else None}

    scans = []
    for s in session["scans"]:
        if not lo <= s["t"] <= hi:
            continue
        v = visit_at(s["t"])
        scans.append({**both(s["t"]), **{k: s[k] for k in s if k not in ("t", "cells")},
                      "last_marked_station_id": v["station_id"] if v else None,
                      "last_marked_station_name": net.station.get(v["station_id"]) if v else None,
                      "line_id": v["line_id"] if v else None, "direction": v["direction"] if v else None,
                      "cells": s["cells"]})
    return {
        "source_file": source, "session_id": session["id"], "mode": session["mode"],
        "timezone": "Asia/Tehran (UTC+03:30)",
        "window": {"from": start, "to": end, "from_t": lo, "to_t": hi},
        "counts": {"scans": len(scans), "marks": len(marks), "visits": len(visits)},
        "visits": [{"station_id": v["station_id"], "station_name": net.station.get(v["station_id"]), "line_id": v["line_id"],
                    "line_name": net.line.get(v["line_id"] or ""), "direction": v["direction"], "taps": v["taps"],
                    "first": both(v["first_t"]), "last": both(v["last_t"]),
                    "scans_during_visit": sum(1 for s in scans if v["first_t"] <= s["t"] <= v["last_t"])} for v in visits],
        "marks": [mark_record(m) for m in sorted(marks, key=lambda m: m["t"])],
        "events": [{**both(e["t"]), **{k: e[k] for k in e if k != "t"}} for e in session.get("events", []) if lo <= e["t"] <= hi],
        "scans": scans,
    }


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("file", type=Path)
    parser.add_argument("--from", dest="start", required=True, help="HH:MM (Tehran time)")
    parser.add_argument("--to", dest="end", required=True, help="HH:MM (Tehran time), the whole minute is included")
    parser.add_argument("--out", type=Path)
    args = parser.parse_args()
    doc = json.loads(args.file.read_text(encoding="utf-8"))
    with sqlite3.connect(paths.MASTER_DB) as conn:
        net = Network(conn)
    result = extract(doc, args.start, args.end, net, args.file.name)
    out = args.out or args.file.with_name(f"{args.file.stem}.{args.start.replace(':', '')}-{args.end.replace(':', '')}.json")
    out.write_text(json.dumps(result, ensure_ascii=False, indent=2), encoding="utf-8")
    c = result["counts"]
    print(f"{out}: {c['scans']} scans, {c['marks']} marks, {c['visits']} station visits, {out.stat().st_size // 1024} KB")
    return 0


if __name__ == "__main__":
    sys.exit(main())

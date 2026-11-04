"""Decide at which station each scan was taken (writes the `label` table).

Sources, strongest first:
  survey   - the user tapped "I am at station X" (mark kind 'arrived')
  confirm  - the user answered "yes" to "Are you at X?"
  sandwich - an unknown stop lies between two known stops on one route, with
             metro-like timing, so its station follows from the line order.
  gps      - BRT: a precise GPS fix, standing within a platform's length of a
             located station (the sky is the witness; no button needed).

Marks that contradict already-verified cells far away are dropped, so a user
standing somewhere else cannot "teach" a station by tapping a button.
"""

import sqlite3
from collections import Counter, defaultdict
from dataclasses import dataclass, field

from .config import LABELING, LabelingConfig
from .db import transaction
from .graph import MetroGraph


@dataclass
class Scan:
    id: int
    t: int
    motion: str
    serving: list[tuple]           # (mcc, mnc, rat, cid) of registered cells


@dataclass
class Stop:
    scans: list[Scan]
    station: int | None = None
    source: str | None = None      # 'mark' | 'cells'

    @property
    def start(self) -> int:
        return self.scans[0].t

    @property
    def end(self) -> int:
        return self.scans[-1].t


@dataclass
class LabelStats:
    sessions: int = 0
    labels: Counter = field(default_factory=Counter)
    dropped_marks: int = 0


def load_known_cells(conn: sqlite3.Connection) -> dict[tuple, dict[int, float]]:
    known: dict[tuple, dict[int, float]] = defaultdict(dict)
    for r in conn.execute("SELECT mcc, mnc, rat, cid, station_id, share FROM cell_station WHERE status = 'verified'"):
        known[(r[0], r[1], r[2], r[3])][r[4]] = r[5]
    return known


def find_stops(scans: list[Scan], cfg: LabelingConfig) -> list[Stop]:
    """Runs of STILL scans long enough to be a station stop."""
    stops, run = [], []
    for scan in scans + [None]:
        if scan is not None and scan.motion == "STILL":
            run.append(scan)
            continue
        if run and run[-1].t - run[0].t >= cfg.min_stop_ms:
            stops.append(Stop(scans=run))
        run = []
    return stops


def vote_station(scans: list[Scan], known: dict[tuple, dict[int, float]]) -> tuple[int | None, float]:
    """Station the verified cells point at, and how strongly (share of votes)."""
    votes: Counter = Counter()
    for scan in scans:
        for key in scan.serving:
            for station, share in known.get(key, {}).items():
                votes[station] += share
    if not votes:
        return None, 0.0
    station, top = votes.most_common(1)[0]
    return station, top / sum(votes.values())


def _mark_window(scans: list[Scan], t: int, before: int, after: int, anchor_ms: int = 10_000) -> list[Scan]:
    """Scans around a mark that still hear the serving cell(s) heard at the mark.

    The accelerometer cannot tell a stopped train from a moving one (measured on the
    first real ride: same intensity distribution), so the window ends where the
    serving cell changes instead - which happens when the train leaves the platform.
    """
    near = [s for s in scans if abs(s.t - t) <= anchor_ms]
    if not near:
        return []
    anchor = min(near, key=lambda s: abs(s.t - t))
    cells = set(anchor.serving)
    if not cells:
        return [anchor]
    i = scans.index(anchor)
    picked = [anchor]
    for s in reversed(scans[:i]):
        if s.t < t - before or not cells & set(s.serving):
            break
        picked.append(s)
    for s in scans[i + 1:]:
        if s.t > t + after or not cells & set(s.serving):
            break
        picked.append(s)
    return picked


def infer_mark_lines(marks: list[tuple], graph: MetroGraph) -> list[tuple]:
    """Fill in the line (platform) of marks recorded without one.

    A mark whose previous or next mark is the neighbouring stop on exactly one line was
    on that line - e.g. Mahdieh marked after Rah Ahan is the line-3 platform, Mahdieh
    marked before Meydan-e Mohammadiyeh is the line-7 one.
    """
    marks = sorted(m if len(m) == 4 else (*m, None) for m in marks)
    arrived = [m for m in marks if m[2] != "confirm_no"]
    out = []
    for m in marks:
        t, station, kind, line = m
        route = None
        if m in arrived:
            i = arrived.index(m)
            # Direction: arriving from the previous mark tells the platform best; at the
            # first station, leaving towards the next mark does.
            routes = graph.routes_linking(arrived[i - 1][1], station) if i > 0 else set()
            if not routes and i + 1 < len(arrived):
                routes = graph.routes_linking(station, arrived[i + 1][1])
            if len(routes) == 1:
                route = next(iter(routes))
            if line is None:
                candidates = set()
                if i > 0:
                    candidates |= graph.lines_linking(arrived[i - 1][1], station)
                if i + 1 < len(arrived):
                    candidates |= graph.lines_linking(station, arrived[i + 1][1])
                if len(candidates) == 1:
                    line = candidates.pop()
            if route is not None and graph.line_of.get(route) != line:
                route = None                       # the platform's line wins over a guess
        out.append((t, station, kind, line, route))
    return out


def label_session(scans: list[Scan], marks: list[tuple], graph: MetroGraph,
                  known: dict[tuple, dict[int, float]], cfg: LabelingConfig,
                  stats: LabelStats, max_mark_hops: int = 2) -> dict[int, tuple]:
    """scan id -> (station, method, confidence, line or None, route or None)."""
    labels: dict[int, tuple] = {}

    # 1) explicit marks
    for t, station, kind, line, route in infer_mark_lines(marks, graph):
        if kind == "confirm_no":
            continue
        if kind == "arrived":
            window = _mark_window(scans, t, cfg.mark_before_ms, cfg.mark_after_ms)
            method, conf = "survey", cfg.survey_confidence
        else:
            window = _mark_window(scans, t, cfg.confirm_window_ms, cfg.confirm_window_ms)
            method, conf = "confirm", cfg.confirm_confidence
        voted, share = vote_station(window, known)
        if voted is not None and share >= cfg.known_stop_min_share:
            hops = graph.hops(voted, station)
            if hops is None or hops > max_mark_hops:
                stats.dropped_marks += 1     # verified cells say this is somewhere else
                continue
        for s in window:
            if labels.get(s.id, (0, "", -1.0))[2] < conf:
                labels[s.id] = (station, method, conf, line, route)

    # 2) stops and the sandwich rule
    stops = find_stops(scans, cfg)
    for stop in stops:
        marked = Counter(labels[s.id][0] for s in stop.scans if s.id in labels)
        if marked:
            stop.station, stop.source = marked.most_common(1)[0][0], "mark"
            continue
        voted, share = vote_station(stop.scans, known)
        if voted is not None and share >= cfg.known_stop_min_share:
            stop.station, stop.source = voted, "cells"

    known_idx = [i for i, s in enumerate(stops) if s.station is not None]
    for i, j in zip(known_idx, known_idx[1:]):
        gap = j - i - 1
        if not 1 <= gap <= cfg.max_sandwich_gap or stops[i].station == stops[j].station:
            continue
        hop_times = [stops[k + 1].start - stops[k].end for k in range(i, j)]
        if any(not cfg.min_hop_ms <= h <= cfg.max_hop_ms for h in hop_times):
            continue                       # not metro-like travel
        between = graph.stations_between(stops[i].station, stops[j].station, gap)
        if between is None:
            continue
        for stop, station in zip(stops[i + 1:j], between):
            for s in stop.scans:
                labels.setdefault(s.id, (station, "sandwich", cfg.sandwich_confidence, None, None))
    return labels


def gps_labels(conn: sqlite3.Connection, cfg: LabelingConfig) -> dict[int, int]:
    """scan id -> BRT station, for scans whose fix places the phone standing at a station."""
    from .brt import FIRST_STATION_ID
    from .osm import distance_m
    stations = [(r[0], r[1], r[2]) for r in conn.execute(
        "SELECT id, lat, lon FROM station WHERE id >= ? AND lat IS NOT NULL", (FIRST_STATION_ID,))]
    if not stations:
        return {}
    out = {}
    for scan_id, lat, lon, acc, speed in conn.execute(
            "SELECT id, gps_lat, gps_lon, gps_acc, gps_speed FROM scan WHERE gps_lat IS NOT NULL AND gps_acc <= ?",
            (cfg.gps_max_accuracy_m,)):
        if speed is not None and speed > cfg.gps_max_speed_mps:
            continue
        sid, d = min(((s, distance_m(lat, lon, la, lo)) for s, la, lo in stations), key=lambda x: x[1])
        if d <= cfg.gps_max_distance_m:
            out[scan_id] = sid
    return out


def run(conn: sqlite3.Connection, cfg: LabelingConfig = LABELING) -> LabelStats:
    graph = MetroGraph.load(conn)
    known = load_known_cells(conn)
    stats = LabelStats()

    serving: dict[int, list[tuple]] = defaultdict(list)
    for r in conn.execute("SELECT scan_id, mcc, mnc, rat, cid FROM scan_cell WHERE registered = 1 AND cid IS NOT NULL"):
        serving[r[0]].append((r[1], r[2], r[3], r[4]))

    rows = []
    for (session_id,) in conn.execute("SELECT id FROM session ORDER BY started_at").fetchall():
        scans = [Scan(id=r[0], t=r[1], motion=r[2], serving=serving.get(r[0], []))
                 for r in conn.execute("SELECT id, t, motion FROM scan WHERE session_id = ? ORDER BY t", (session_id,))]
        marks = conn.execute("SELECT t, station_id, kind, line_id FROM mark WHERE session_id = ?",
                             (session_id,)).fetchall()
        labels = label_session(scans, [tuple(m) for m in marks], graph, known, cfg, stats)
        stats.sessions += 1
        for scan_id, (station, method, conf, line, route) in labels.items():
            rows.append((scan_id, station, method, conf, line, route))
            stats.labels[method] += 1

    # BRT scans placed by GPS, where no stronger label (a survey mark) exists.
    by_scan = {r[0]: r for r in rows}
    for scan_id, station in gps_labels(conn, cfg).items():
        if scan_id not in by_scan or by_scan[scan_id][3] < cfg.gps_confidence:
            by_scan[scan_id] = (scan_id, station, "gps", cfg.gps_confidence, None, None)
            stats.labels["gps"] += 1
    rows = list(by_scan.values())

    with transaction(conn):
        conn.execute("DELETE FROM label")
        conn.executemany("INSERT INTO label (scan_id, station_id, method, confidence, line_id, route_id) "
                         "VALUES (?, ?, ?, ?, ?, ?)", rows)
    return stats

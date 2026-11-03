"""Human-readable review of a recorded session: what the app saw, decided and was told.

Works even when no cell was heard: the event log (screen, location, stalls, answers)
and the scan timing alone explain most problems.
"""

import datetime as dt
import sqlite3
from collections import Counter

TEHRAN = dt.timezone(dt.timedelta(hours=3, minutes=30))
GAP_S = 10


def _clock(ms: int) -> str:
    return dt.datetime.fromtimestamp(ms / 1000, TEHRAN).strftime("%H:%M:%S")


def find_session(conn: sqlite3.Connection, prefix: str | None) -> str | None:
    if prefix:
        row = conn.execute("SELECT id FROM session WHERE id LIKE ? || '%' ORDER BY started_at DESC", (prefix,)).fetchone()
    else:
        row = conn.execute("SELECT id FROM session ORDER BY started_at DESC").fetchone()
    return row[0] if row else None


def review(conn: sqlite3.Connection, session_id: str) -> list[str]:
    name = dict(conn.execute("SELECT id, name_fa FROM station"))
    st = lambda i: name.get(i, "?") if i is not None else "-"
    s = conn.execute("SELECT id, device_hash, mode, started_at, ended_at FROM session WHERE id = ?", (session_id,)).fetchone()
    scans = conn.execute(
        "SELECT s.id, s.t, (SELECT COUNT(*) FROM scan_cell c WHERE c.scan_id = s.id), s.est_station_id, s.est_p "
        "FROM scan s WHERE s.session_id = ? ORDER BY s.t", (session_id,)).fetchall()
    events = conn.execute(
        "SELECT t, type, station_id, line_id, value, detail FROM session_event WHERE session_id = ? ORDER BY t, id",
        (session_id,)).fetchall()
    out = []
    end = s[4] or (scans[-1][1] if scans else s[3])
    out.append(f"session {s[0][:8]}  mode={s[2]}  device={s[1][:8]}  {_clock(s[3])} -> {_clock(end)} "
               f"({(end - s[3]) / 60000:.1f} min)")

    if scans:
        empty = sum(1 for sc in scans if sc[2] == 0)
        out.append(f"scans: {len(scans)}, without any cell: {empty} ({100 * empty / len(scans):.0f}%)")
        gaps = [(a[1], b[1]) for a, b in zip(scans, scans[1:]) if b[1] - a[1] > GAP_S * 1000]
        if gaps:
            out.append(f"gaps > {GAP_S}s (app not scanning): " +
                       ", ".join(f"{_clock(a)} {(b - a) / 1000:.0f}s" for a, b in gaps))
        known = [sc for sc in scans if sc[3] is not None]
        out.append(f"scans with a station estimate: {len(known)} ({100 * len(known) / len(scans):.0f}%)")
    else:
        out.append("no scans recorded")

    counts = Counter(e[1] for e in events)
    if counts:
        out.append("events: " + ", ".join(f"{k}={v}" for k, v in sorted(counts.items())))

    yes, no, fixed = counts.get("feedback_yes", 0), counts.get("feedback_no", 0), counts.get("feedback_correction", 0)
    if yes + no:
        out.append(f"detection checked by the user: {yes} right, {no} wrong -> {100 * yes / (yes + no):.0f}% correct"
                   + (f"; {fixed} corrected stations" if fixed else ""))
    if counts.get("ask"):
        unanswered = counts["ask"] - yes - no
        if unanswered > 0:
            out.append(f"questions left unanswered: {unanswered}")

    out.append("timeline:")
    interesting = {"start", "stop", "arrived", "ask", "feedback_yes", "feedback_no", "feedback_correction",
                   "feedback_timeout", "off_route", "pre_alarm", "destination", "trip_set", "trip_cleared",
                   "location_off", "location_on", "no_cells", "cells_back", "stall", "error", "screen_off", "screen_on",
                   "train"}
    for t, typ, station, line, value, detail in events:
        if typ not in interesting:
            continue
        parts = [f"  {_clock(t)}  {typ:<20}"]
        if station is not None:
            parts.append(st(station))
        if line:
            parts.append(f"[{line}]")
        if value is not None:
            parts.append(f"{value:.2f}" if typ == "arrived" else f"delay {value:+.0f}s" if typ == "train" else f"{value:g}")
        if detail:
            parts.append(f"({detail})")
        out.append(" ".join(parts))
    return out

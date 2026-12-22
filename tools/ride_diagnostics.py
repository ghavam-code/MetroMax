"""Summarise detection without treating manual marks as engine inputs."""
WINDOW_MS = 60_000


def diagnostics(session, rows):
    """Count marks with a matching estimate within one minute, separately from arrival alarms."""
    scans = [r for r in rows if r[1] == "scan"]
    marks = [m for m in session.get("marks", []) if m["kind"] == "arrived"]
    missed = [m["station_id"] for m in marks if not any(
        station == m["station_id"] and abs(t - m["t"]) <= WINDOW_MS
        for t, _, station, _ in scans)]
    return dict(marks=len(marks), missed=missed,
                arrivals=[r[2] for r in rows if r[1] == "arrival"],
                reroutes=[r[2] for r in rows if r[1] == "reroute"],
                ends=[r[2] for r in rows if r[1] == "end"],
                alerts=[r[2] for r in rows if r[1] in ("late", "off")])

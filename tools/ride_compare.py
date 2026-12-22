"""Compare transfer decisions with the recorded timeline and a guard-only control."""
from ride_diagnostics import diagnostics


def compare(session, passes, destination):
    before, after = [diagnostics(session, rows) for rows in passes]
    scans = session["scans"]
    return dict(scans=len(scans), cells=sum(bool(s["cells"]) for s in scans),
                gps=sum(bool(s.get("gps")) for s in scans),
                stale=sum((s.get("gps") or {}).get("age_ms", 0) > 10000
                          for s in scans if (s.get("gps") or {}).get("age_ms") is not None),
                recorded=[(e["t"], e.get("station_id")) for e in session.get("events", [])
                          if e["type"] == "transit_mode" and "rerouted=" in (e.get("detail") or "")],
                before=before, after=after, arrived=after["ends"] == [destination])

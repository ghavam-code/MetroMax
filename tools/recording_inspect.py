"""Validate and isolate one session. Never infer the destination from the last reroute."""
import json


def select(raw, index=None):
    """Keep the original order. Reject a broken timeline instead of silently sorting it."""
    doc = json.loads(raw)
    if doc.get("format") not in {"metromax.export.v1", "metroyab.export.v1"}:
        raise ValueError("قالب ضبط پشتیبانی نمی‌شود.")
    sessions = doc["sessions"]
    if index is None:
        index = max(range(len(sessions)), key=lambda i: sessions[i]["started_at"])
    if not 0 <= index < len(sessions):
        raise ValueError("شماره جلسه معتبر نیست.")
    session = sessions[index]
    times = [s["t"] for s in session["scans"]]
    if not times or times != sorted(times):
        raise ValueError("نمونه‌ها خالی یا نامرتب هستند.")
    return dict(doc, sessions=[session])


def endpoints(session):
    """Use only the initial explicit request, never a later automatic correction."""
    import re
    for event in session.get("events", []):
        if event["type"] == "arrived":
            break
        if event["type"] == "trip_set":
            match = re.search(r"\borigin=(\d+)\b", event.get("detail") or "")
            if match and "leg=" not in event["detail"] and event.get("station_id"):
                return int(match[1]), event["station_id"]
            break
    return None, None

"""Validate the export shape before the importer can write part of a recording."""

from math import isfinite

SQLITE_INT_MIN = -(1 << 63)
SQLITE_INT_MAX = (1 << 63) - 1


def _object(value, path: str) -> dict:
    """Require an object before any caller accesses its fields."""
    if not isinstance(value, dict):
        raise ValueError(f"{path}: expected an object")
    return value


def _records(parent: dict, field: str, path: str):
    """Yield object items and their paths, allowing an absent optional list in older exports."""
    items = parent.get(field)
    if items is None:
        return
    if not isinstance(items, list):
        raise ValueError(f"{path}.{field}: expected an array")
    for index, item in enumerate(items):
        item_path = f"{path}.{field}[{index}]"
        yield _object(item, item_path), item_path


def _fields(record: dict, path: str, *, text=(), integers=(), numbers=(), codes=()) -> None:
    """Check consumed scalar fields, including the integer range supported by SQLite."""
    for field in text:
        value = record.get(field)
        if value is not None:
            _text(value, f"{path}.{field}")
    for field in (*integers, *numbers):
        value = record.get(field)
        if value is None:
            continue
        if type(value) is int and SQLITE_INT_MIN <= value <= SQLITE_INT_MAX:
            continue
        if field in numbers and type(value) is float and isfinite(value):
            continue
        expected = "a finite number" if field in numbers else "a signed 64-bit integer"
        raise ValueError(f"{path}.{field}: expected {expected}")
    for field in codes:
        value = record.get(field)
        if isinstance(value, str):
            _text(value, f"{path}.{field}")
        elif value is not None and type(value) is not int:
            raise ValueError(f"{path}.{field}: expected a string or integer code")


def _text(value, path: str) -> None:
    """Reject strings that SQLite cannot encode, including unpaired surrogate escapes."""
    if not isinstance(value, str):
        raise ValueError(f"{path}: expected a string")
    try:
        value.encode("utf-8")
    except UnicodeEncodeError as exc:
        raise ValueError(f"{path}: expected valid Unicode") from exc


def valid_session_id(value: object) -> bool:
    """Keep the original case and bytes of legacy identifiers, including non-UUIDs."""
    if not isinstance(value, str) or not value.strip() or "\x00" in value:
        return False
    try:
        value.encode("utf-8")
    except UnicodeEncodeError:
        return False
    return True


def validate_document(value: object) -> dict:
    """Check every record before import while leaving plausibility checks to the importer."""
    doc = _object(value, "export")
    _fields(doc, "export", text=("format", "app_version"))
    _fields(_object(doc.get("device"), "export.device"), "export.device", text=("id", "model"),
            integers=("sdk",))
    for session, path in _records(doc, "sessions", "export"):
        # Session identity is a per-record rejection, never a document-level conversion.
        if not valid_session_id(session.get("id")):
            continue
        _fields(session, path, text=("mode",), integers=("started_at", "ended_at"))
        for scan, scan_path in _records(session, "scans", path):
            _fields(scan, scan_path, text=("motion", "est_line_id"), integers=("t", "est_station_id"),
                    numbers=("pressure", "motion_level", "est_p"))
            gps = scan.get("gps")
            if gps is not None:
                gps_path = f"{scan_path}.gps"
                _fields(_object(gps, gps_path), gps_path, integers=("age_ms",),
                        numbers=("lat", "lon", "acc", "speed"))
            for cell, cell_path in _records(scan, "cells", scan_path):
                _fields(cell, cell_path, text=("rat",), codes=("mcc", "mnc"),
                        integers=("slot", "area", "cid", "pci", "arfcn", "rsrp", "rsrq"))
                if cell.get("reg") not in (None, True, False):
                    raise ValueError(f"{cell_path}.reg: expected a boolean")
        for event, event_path in _records(session, "events", path):
            _fields(event, event_path, text=("type", "line_id", "detail"),
                    integers=("t", "station_id"), numbers=("value",))
        for mark, mark_path in _records(session, "marks", path):
            _fields(mark, mark_path, text=("kind", "line_id"), integers=("t", "station_id"))
    return doc

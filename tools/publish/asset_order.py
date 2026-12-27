"""Preserve editorial order independently of PostgreSQL row layout and collation."""
import hashlib
import json

KEYS = {"places": ("s", "n", "c"), "facilities": ("s", "k", "t"),
        "transfers": ("metro_id", "platform_id", "line_id", "direction")}


def identity(group, row):
    if group == "stories":
        return str(next(row[key] for key in ("s", "station", "id") if key in row))
    fields = [str(row.get(key, "")) for key in KEYS[group]]
    return hashlib.sha256(json.dumps(fields, ensure_ascii=False).encode()).hexdigest()


def ordering(guide, stories, transfers):
    """Only store primary key fingerprints. Changes to other fields keep their positions."""
    groups = dict(places=guide["places"], facilities=guide["facilities"],
                  stories=stories["stories"], transfers=transfers)
    return {group: [identity(group, row) for row in rows] for group, rows in groups.items()}


def arrange(order, group, rows):
    """Append previously unseen keys in the query's stable fallback order."""
    positions = {key: i for i, key in enumerate(order.get(group, []))}
    rows.sort(key=lambda row: positions.get(identity(group, row), len(positions)))

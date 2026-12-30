"""Owner decisions applied to historical seed rows before any projection."""
from pathlib import Path

TRANSFERS = Path(__file__).with_name("approved_transfers.csv")
MERGES = {101152: 101130}


def apply_groups(rows):
    """Keep physical ids and resolve approved roots, rejecting cycles and conflicting new seeds."""
    rows = list(rows)
    raw = {int(r["station_id"]): int(r["logical_id"]) for r in rows}
    if len(raw) != len(rows):
        raise ValueError("Duplicate BRT platform")
    for sid, target in MERGES.items():
        if raw.get(sid) not in (sid, target) or raw.get(target) != target:
            raise ValueError("Review BRT group before replacing approved mapping")
        raw[sid] = target
    for row in rows:
        current = int(row["station_id"])
        seen = set()
        while raw[current] != current:
            if current in seen or raw[current] not in raw:
                raise ValueError("Broken BRT group")
            seen.add(current)
            current = raw[current]
        yield dict(row, logical_id=str(current))


def groups(path):
    """Read the same approved platform map in standalone and catalog builds."""
    import csv
    with path.open(encoding="utf-8-sig", newline="") as stream:
        return {int(r["station_id"]): int(r["logical_id"]) for r in apply_groups(csv.DictReader(stream))}

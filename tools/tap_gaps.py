"""The time between consecutive taps at every station of a recording, to spot early taps (read-only).

A normal visit is a burst: the person taps several times in a few seconds when the train stops. A tap that comes long
before the burst (a gap of more than --gap seconds inside one visit) was made too early - the next station tapped while the
train still stood at the previous one. Visits are the taps of one station less than 3 minutes apart.

    python tools/tap_gaps.py data/review/<file>.json                # the table, also written to <file>.tap-gaps.txt
    python tools/tap_gaps.py <file> --gap 20                        # flag gaps longer than 20 s (default 30)
"""
import argparse
import datetime as dt
import json
import sqlite3
import statistics
import sys
from pathlib import Path

from metro_tools import paths

TEHRAN = dt.timezone(dt.timedelta(hours=3, minutes=30))
VISIT_GAP_MS = 180_000


def clock(ms: int) -> str:
    return dt.datetime.fromtimestamp(ms / 1000, TEHRAN).strftime("%H:%M:%S")


def visits(marks: list[dict]) -> list[dict]:
    """Taps grouped by station: [{station, line, taps: [t...]}] in time order."""
    out: list[dict] = []
    for m in sorted(marks, key=lambda m: m["t"]):
        last = next((v for v in reversed(out) if v["station"] == m["station_id"]), None)
        if last and m["t"] - last["taps"][-1] < VISIT_GAP_MS:
            last["taps"].append(m["t"])
        else:
            out.append({"station": m["station_id"], "line": m.get("line_id"), "taps": [m["t"]]})
    return sorted(out, key=lambda v: v["taps"][0])


def gaps_of(taps: list[int]) -> list[float]:
    return [round((b - a) / 1000, 1) for a, b in zip(taps, taps[1:])]


def report(marks: list[dict], names: dict[int, str], limit: float) -> list[str]:
    lines = [f"{'from':<9}{'to':<9}{'station':<24}{'line':<10}{'taps':>5}{'span s':>8}{'min':>6}{'max':>7}{'mean':>7}  flagged (gap > {limit:g} s)"]
    flagged = 0
    for v in visits(marks):
        taps, gaps = v["taps"], gaps_of(v["taps"])
        big = [(g, clock(taps[i + 1])) for i, g in enumerate(gaps) if g > limit]
        note = ""
        if big:
            flagged += 1
            first_burst = next(i + 1 for i, g in enumerate(gaps) if g > limit)
            note = f"{len(taps[:first_burst])} tap(s) before a {big[0][0]:g} s gap (burst starts {big[0][1]})"
        lines.append(f"{clock(taps[0]):<9}{clock(taps[-1]):<9}{names.get(v['station'], str(v['station'])):<24}{v['line'] or '-':<10}"
                     f"{len(taps):>5}{(taps[-1] - taps[0]) / 1000:>8.1f}{min(gaps) if gaps else 0:>6.1f}{max(gaps) if gaps else 0:>7.1f}"
                     f"{statistics.mean(gaps) if gaps else 0:>7.1f}  {note}")
    lines.append(f"\n{len(visits(marks))} visits, {flagged} with a gap longer than {limit:g} s")
    return lines


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("file", type=Path)
    parser.add_argument("--gap", type=float, default=30.0)
    args = parser.parse_args()
    doc = json.loads(args.file.read_text(encoding="utf-8"))
    session = max(doc["sessions"], key=lambda s: len(s["scans"]))
    with sqlite3.connect(paths.MASTER_DB) as conn:
        names = dict(conn.execute("SELECT id, name_fa FROM station"))
    text = "\n".join(report(session["marks"], names, args.gap)) + "\n"
    args.file.with_suffix(".tap-gaps.txt").write_text(text, encoding="utf-8")
    sys.stdout.buffer.write(text.encode("utf-8"))
    return 0


if __name__ == "__main__":
    sys.exit(main())

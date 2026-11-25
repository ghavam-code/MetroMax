"""How big the on-phone journal grows: an estimate for N hours of scans, from the real scans in the master database.

A scan row and its cell rows are measured by their content (text lengths, 8 bytes per number), plus the index and page
overhead SQLite adds. It is an estimate (the real file also has free pages), good enough to see whether eight hours of
tracking makes the journal a problem and how much of it the upload then clears.

    python tools/sim/journal_size.py          # 8 hours, one scan every 3 s
    python tools/sim/journal_size.py --hours 4 --interval 5
"""
import argparse
import sqlite3
import sys
from pathlib import Path

MASTER_DB = Path(__file__).resolve().parents[2] / "data" / "metro_master.db"
OVERHEAD = 1.35        # indexes, page slack, row headers


def row_bytes(conn: sqlite3.Connection, table: str, sample: int = 20_000) -> float:
    """Average payload bytes of a row of [table], counting text by length and numbers as 8 bytes."""
    columns = [r[1] for r in conn.execute(f'PRAGMA table_info("{table}")')]
    expr = " + ".join(f'CASE WHEN typeof("{c}") = \'text\' THEN length("{c}") WHEN "{c}" IS NULL THEN 1 ELSE 8 END' for c in columns)
    total, count = conn.execute(f'SELECT SUM({expr}), COUNT(*) FROM (SELECT * FROM "{table}" LIMIT {sample})').fetchone()
    return (total or 0) / max(count or 1, 1)


def estimate(scan_bytes: float, cell_bytes: float, cells_per_scan: float, scans: int) -> float:
    """Megabytes for [scans] scans of the given average size (with the SQLite overhead)."""
    return scans * (scan_bytes + cells_per_scan * cell_bytes) * OVERHEAD / (1024 * 1024)


def main(argv=None) -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--hours", type=float, default=8.0)
    parser.add_argument("--interval", type=float, default=3.0, help="seconds between scans")
    args = parser.parse_args(argv)
    if not MASTER_DB.exists():
        print("no master database:", MASTER_DB)
        return 1
    with sqlite3.connect(MASTER_DB) as conn:
        scans = conn.execute("SELECT COUNT(*) FROM scan").fetchone()[0]
        cells = conn.execute("SELECT COUNT(*) FROM scan_cell").fetchone()[0]
        if not scans:
            print("the master database has no scans")
            return 1
        scan_b, cell_b = row_bytes(conn, "scan"), row_bytes(conn, "scan_cell")
    per_scan = cells / scans
    count = int(args.hours * 3600 / args.interval)
    print(f"from {scans} real scans: {scan_b:.0f} B per scan row, {cell_b:.0f} B per cell row, {per_scan:.1f} cells per scan")
    print(f"{args.hours:g} h at {args.interval:g} s = {count} scans -> about {estimate(scan_b, cell_b, per_scan, count):.1f} MB in the journal")
    return 0


if __name__ == "__main__":
    sys.exit(main())

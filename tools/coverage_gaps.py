"""Which lines and stations still have no collected data (to plan the next survey days).

A station has data when at least one labelled scan puts a phone there (survey marks, confirmed answers, sandwiches), or
when a verified cell is known for it. A line has data when any of its stations has. Read-only.

    python tools/coverage_gaps.py                 # the lists, to the console and to work/coverage_gaps.txt
    python tools/coverage_gaps.py --line tehran-7 # only the stations of one line
"""
import argparse
import sqlite3
from pathlib import Path

from metro_tools import paths

OUT = paths.REPO / "work" / "coverage_gaps.txt"


def load(conn: sqlite3.Connection):
    stations = {sid: (name, line_ids) for sid, name, line_ids in conn.execute(
        """SELECT s.id, s.name_fa, COALESCE(GROUP_CONCAT(DISTINCT r.line_id), '')
           FROM station s
           LEFT JOIN route_stop rs ON rs.station_id = s.id
           LEFT JOIN route r ON r.id = rs.route_id
           WHERE s.active = 1 OR s.active IS NULL
           GROUP BY s.id""")}
    lines = {lid: name for lid, name in conn.execute("SELECT id, name_fa FROM line WHERE active = 1 OR active IS NULL")}
    surveyed = {sid: n for sid, n in conn.execute("SELECT station_id, COUNT(*) FROM label GROUP BY station_id")}
    verified = {sid for (sid,) in conn.execute("SELECT DISTINCT station_id FROM cell_station WHERE status = 'verified'")}
    return stations, lines, surveyed, verified


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--line", help="only this line id, e.g. tehran-7")
    args = parser.parse_args()
    with sqlite3.connect(paths.MASTER_DB) as conn:
        stations, lines, surveyed, verified = load(conn)
    out = []
    no_data_stations = []
    for sid, (name, line_ids) in sorted(stations.items(), key=lambda kv: kv[1][0]):
        if args.line and args.line not in line_ids.split(","):
            continue
        n = surveyed.get(sid, 0)
        if n == 0 and sid not in verified:
            no_data_stations.append((sid, name, line_ids))
    out.append(f"ایستگاه‌های بدون هیچ داده ({len(no_data_stations)} از {len(stations)}):")
    for sid, name, line_ids in no_data_stations:
        out.append(f"  {sid:>4}  {name}  [{line_ids}]")
    out.append("")
    out.append("خطوط و تعداد ایستگاه بدون داده:")
    for lid, lname in sorted(lines.items()):
        if args.line and lid != args.line:
            continue
        on_line = [sid for sid, (_, lids) in stations.items() if lid in lids.split(",")]
        missing = [sid for sid in on_line if surveyed.get(sid, 0) == 0 and sid not in verified]
        if on_line:
            out.append(f"  {lid:<12} {lname:<24} {len(missing):>3} از {len(on_line)} ایستگاه بدون داده")
    text = "\n".join(out) + "\n"
    OUT.parent.mkdir(exist_ok=True)
    OUT.write_text(text, encoding="utf-8")
    print(text)
    print(f"written to {OUT}")


if __name__ == "__main__":
    main()

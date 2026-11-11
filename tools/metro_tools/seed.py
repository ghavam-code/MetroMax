"""Seed CSVs (data/seed/*.csv) <-> OSM data <-> master database.

The CSVs are the hand-editable source of truth for reference data and are kept
in git. Re-generating them from OSM keeps existing station ids (matched by OSM
node id) and keeps manual edits of existing station rows.
"""

import csv
import sqlite3
from pathlib import Path

from . import paths
from .db import transaction
from .osm import ParsedOsm, merge_key

LINES_CSV = "lines.csv"
STATIONS_CSV = "stations.csv"
ROUTES_CSV = "routes.csv"
ROUTE_STOPS_CSV = "route_stops.csv"
SCHEMATIC_CSV = "schematic.csv"     # written by the `layout` command
SCHEMATIC_BENDS_CSV = "schematic_bends.csv"
# Hand-maintained: stations trains pass without stopping, and stations missing from OSM.
SERVICE_OVERRIDES_CSV = "service_overrides.csv"

LINE_FIELDS = ["id", "ref", "network", "name_fa", "name_en", "color"]
STATION_FIELDS = ["id", "name_fa", "name_en", "lat", "lon", "underground", "osm_ids"]
# Hand-maintained status: which stations are at ground level (GPS helps place them) and which lines/stations are active.
STATION_STATUS_CSV = "station_status.csv"
LINE_STATUS_CSV = "line_status.csv"
ROUTE_FIELDS = ["id", "line_id", "osm_id", "name_fa", "name_en"]
ROUTE_STOP_FIELDS = ["route_id", "seq", "station_id"]


def read_csv(path: Path) -> list[dict]:
    if not path.exists():
        return []
    with path.open(encoding="utf-8", newline="") as f:
        return list(csv.DictReader(f))


def write_csv(path: Path, fields: list[str], rows: list[dict]) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open("w", encoding="utf-8", newline="") as f:
        writer = csv.DictWriter(f, fieldnames=fields, lineterminator="\n")
        writer.writeheader()
        for row in rows:
            writer.writerow({k: "" if row.get(k) is None else row[k] for k in fields})


_TO_PERSIAN_DIGITS = str.maketrans("0123456789", "۰۱۲۳۴۵۶۷۸۹")


def _osm_id_set(value: str) -> set[int]:
    return {int(x) for x in value.split(";") if x.strip()}


def write_seed_from_osm(parsed: ParsedOsm, seed_dir: Path = paths.SEED) -> dict[str, int]:
    existing = read_csv(seed_dir / STATIONS_CSV)
    by_osm: dict[int, dict] = {}
    by_name: dict[str, dict] = {}
    for row in existing:
        for osm_id in _osm_id_set(row["osm_ids"]):
            by_osm[osm_id] = row
        by_name.setdefault(merge_key(row["name_fa"]), row)
    next_id = max((int(r["id"]) for r in existing), default=0) + 1

    station_rows: dict[int, dict] = {int(r["id"]): r for r in existing}
    id_of_index: dict[int, int] = {}
    for idx, st in enumerate(parsed.stations):
        row = next((by_osm[o] for o in st.osm_ids if o in by_osm), None) or by_name.get(merge_key(st.name_fa))
        if row is None:
            row = {
                "id": str(next_id), "name_fa": st.name_fa, "name_en": st.name_en,
                "lat": f"{st.lat:.6f}", "lon": f"{st.lon:.6f}",
                "underground": "" if st.underground is None else str(st.underground),
                "osm_ids": "",
            }
            station_rows[next_id] = row
            next_id += 1
        row["osm_ids"] = ";".join(str(o) for o in sorted(_osm_id_set(row["osm_ids"]) | st.osm_ids))
        id_of_index[idx] = int(row["id"])

    lines: dict[str, dict] = {}
    routes, stops = [], []
    for route in parsed.routes:
        lines.setdefault(route.line_key, {
            "id": route.line_key, "ref": route.line_ref, "network": route.network,
            "name_fa": f"خط {route.line_ref.translate(_TO_PERSIAN_DIGITS)}", "name_en": f"Line {route.line_ref}",
            "color": route.color,
        })
        route_id = f"{route.line_key}:{route.osm_id}"
        # Passengers know a direction by its terminus ("towards Tajrish").
        terminus = station_rows[id_of_index[route.stations[-1]]]
        routes.append({"id": route_id, "line_id": route.line_key, "osm_id": route.osm_id,
                       "name_fa": f"به سمت {terminus['name_fa']}", "name_en": f"towards {terminus['name_en']}"})
        stops.extend({"route_id": route_id, "seq": seq, "station_id": id_of_index[idx]}
                     for seq, idx in enumerate(route.stations))

    # Lines keep manual edits (e.g. a nicer name or colour) as well.
    for row in read_csv(seed_dir / LINES_CSV):
        if row["id"] in lines:
            lines[row["id"]] = row

    write_csv(seed_dir / LINES_CSV, LINE_FIELDS, sorted(lines.values(), key=lambda r: r["id"]))
    write_csv(seed_dir / STATIONS_CSV, STATION_FIELDS, [station_rows[k] for k in sorted(station_rows)])
    write_csv(seed_dir / ROUTES_CSV, ROUTE_FIELDS, routes)
    write_csv(seed_dir / ROUTE_STOPS_CSV, ROUTE_STOP_FIELDS, stops)
    return {"lines": len(lines), "stations": len(station_rows), "routes": len(routes), "route_stops": len(stops)}


def _nullable(value: str, cast):
    return None if value is None or value.strip() == "" else cast(value)


def _apply_overrides(stops: list[dict], routes: list[dict], stations: list[dict],
                     overrides: list[dict]) -> list[tuple]:
    """route_stop rows (route_id, seq, station_id, service) with the manual overrides applied.

    An override either flags a station of a line as passed without stopping, or - with
    insert_between_a/b - adds a station OSM does not list between two neighbours.
    """
    by_name = {s["name_fa"]: int(s["id"]) for s in stations}
    line_of = {r["id"]: r["line_id"] for r in routes}
    seqs: dict[str, list[list[int]]] = {}
    for s in sorted(stops, key=lambda s: (s["route_id"], int(s["seq"]))):
        seqs.setdefault(s["route_id"], []).append([int(s["station_id"]), 1])
    for o in overrides:
        sid = by_name.get(o["station_name_fa"])
        if sid is None:
            raise KeyError(f"{SERVICE_OVERRIDES_CSV}: unknown station {o['station_name_fa']!r}")
        a, b = by_name.get(o.get("insert_between_a") or ""), by_name.get(o.get("insert_between_b") or "")
        for route_id, seq in seqs.items():
            if line_of[route_id] != o["line_id"]:
                continue
            ids = [x[0] for x in seq]
            if sid not in ids and a is not None and b is not None:
                for i in range(len(ids) - 1):
                    if {ids[i], ids[i + 1]} == {a, b}:
                        seq.insert(i + 1, [sid, 1])
                        break
            for item in seq:
                if item[0] == sid:
                    item[1] = int(o["service"])
    return [(route_id, n, sid, service) for route_id, seq in seqs.items() for n, (sid, service) in enumerate(seq)]


def _clock_s(value: str) -> int | None:
    """'06:30' -> seconds after midnight; empty -> None."""
    if not value or not value.strip():
        return None
    h, m = value.strip().split(":")
    return int(h) * 3600 + int(m) * 60


def _line_times(rows: list[dict], stops: list[dict], routes: list[dict]) -> list[tuple]:
    """line_time rows: the end-to-end time spread over the line's hops (its longest route)."""
    line_of = {r["id"]: r["line_id"] for r in routes}
    per_route: dict[str, int] = {}
    for s in stops:
        per_route[s["route_id"]] = per_route.get(s["route_id"], 0) + 1
    hops: dict[str, int] = {}
    for route_id, n in per_route.items():
        line = line_of.get(route_id)
        if line:
            hops[line] = max(hops.get(line, 0), n - 1)
    out = []
    for r in rows:
        n = hops.get(r["line_id"])
        if not n:
            continue
        out.append((r["line_id"], round(float(r["end_to_end_min"]) * 60 / n),
                    round(float(r["headway_day_min"]) * 60), round(float(r["headway_night_min"]) * 60),
                    _clock_s(r.get("first", "")), _clock_s(r.get("last", ""))))
    return out


def load_seed(conn: sqlite3.Connection, seed_dir: Path = paths.SEED) -> dict[str, int]:
    """Replace reference tables with the CSV content (stations are upserted, never deleted)."""
    lines = read_csv(seed_dir / LINES_CSV)
    stations = read_csv(seed_dir / STATIONS_CSV)
    routes = read_csv(seed_dir / ROUTES_CSV)
    stops = read_csv(seed_dir / ROUTE_STOPS_CSV)
    # The BRT keeps its own seed (brt.py) so re-fetching either never touches the other.
    brt_dir = seed_dir / "brt"
    brt_stops = read_csv(brt_dir / ROUTE_STOPS_CSV)
    lines += read_csv(brt_dir / LINES_CSV)
    stations += read_csv(brt_dir / STATIONS_CSV)
    routes += read_csv(brt_dir / ROUTES_CSV)
    # Karaj lines not open yet (tools/gen_karaj_seed.py): stored, hidden in the app by line_status.csv.
    karaj_dir = seed_dir / "karaj"
    karaj_stops = read_csv(karaj_dir / ROUTE_STOPS_CSV)
    lines += read_csv(karaj_dir / LINES_CSV)
    stations += read_csv(karaj_dir / STATIONS_CSV)
    routes += read_csv(karaj_dir / ROUTES_CSV)
    if not stations:
        raise FileNotFoundError(f"no stations in {seed_dir}; run `fetch-osm` first")
    schematic = {int(r["station_id"]): (float(r["map_x"]), float(r["map_y"]))
                 for r in read_csv(seed_dir / SCHEMATIC_CSV)}

    with transaction(conn):
        # Stations are referenced by observations, so update in place instead of deleting.
        conn.executemany(
            """INSERT INTO station (id, name_fa, name_en, lat, lon, underground, osm_ids)
               VALUES (:id, :name_fa, :name_en, :lat, :lon, :underground, :osm_ids)
               ON CONFLICT(id) DO UPDATE SET name_fa=excluded.name_fa, name_en=excluded.name_en,
                   lat=excluded.lat, lon=excluded.lon, underground=excluded.underground,
                   osm_ids=excluded.osm_ids""",
            [{**s, "id": int(s["id"]), "lat": _nullable(s["lat"], float), "lon": _nullable(s["lon"], float),
              "underground": _nullable(s["underground"], int)} for s in stations],
        )
        conn.execute("UPDATE station SET map_x = NULL, map_y = NULL")
        conn.executemany("UPDATE station SET map_x = ?, map_y = ? WHERE id = ?",
                         [(x, y, sid) for sid, (x, y) in schematic.items()])
        conn.executemany("UPDATE station SET surface = ?, active = ? WHERE id = ?",
                         [(int(r["surface"]), int(r["active"]), int(r["id"])) for r in read_csv(seed_dir / STATION_STATUS_CSV)])
        conn.execute("DELETE FROM geo_track")
        conn.executemany("INSERT OR IGNORE INTO geo_track (line_id, station_a, station_b, seq, lat, lon) VALUES (?, ?, ?, ?, ?, ?)",
                         [(r["line_id"], int(r["station_a"]), int(r["station_b"]), int(r["seq"]), float(r["lat"]), float(r["lon"]))
                          for r in read_csv(seed_dir / "geo_tracks.csv")])
        conn.execute("DELETE FROM track_bend")
        conn.executemany("INSERT INTO track_bend (line_id, station_a, station_b, seq, x, y) VALUES (?, ?, ?, ?, ?, ?)",
                         [(r["line_id"], int(r["station_a"]), int(r["station_b"]), int(r["seq"]),
                           float(r["x"]), float(r["y"])) for r in read_csv(seed_dir / SCHEMATIC_BENDS_CSV)])
        # The timetable references routes; cmd_load_seed rebuilds it right after.
        conn.execute("DELETE FROM tt_trip")
        conn.execute("DELETE FROM tt_pattern_stop")
        conn.execute("DELETE FROM tt_pattern")
        conn.execute("DELETE FROM route_stop")
        conn.execute("DELETE FROM line_time")
        conn.execute("DELETE FROM route")
        conn.execute("DELETE FROM line")
        conn.executemany("INSERT INTO line (id, ref, network, name_fa, name_en, color) "
                         "VALUES (:id, :ref, :network, :name_fa, :name_en, :color)", lines)
        conn.executemany("UPDATE line SET active = ? WHERE id = ?",
                         [(int(r["active"]), r["id"]) for r in read_csv(seed_dir / LINE_STATUS_CSV)])
        conn.executemany("INSERT INTO route (id, line_id, osm_id, name_fa, name_en) "
                         "VALUES (:id, :line_id, :osm_id, :name_fa, :name_en)",
                         [{**r, "osm_id": _nullable(r["osm_id"], int)} for r in routes])
        conn.executemany("INSERT INTO route_stop (route_id, seq, station_id, service) VALUES (?, ?, ?, ?)",
                         _apply_overrides(stops, routes, stations, read_csv(seed_dir / SERVICE_OVERRIDES_CSV)))
        # Every BRT bus stops at every station (no overrides).
        conn.executemany("INSERT INTO route_stop (route_id, seq, station_id, service) VALUES (?, ?, ?, ?)",
                         [(r["route_id"], int(r["seq"]), int(r["station_id"]), int(r.get("service") or 1)) for r in brt_stops + karaj_stops])
        conn.executemany("INSERT INTO line_time (line_id, hop_s, headway_day_s, headway_night_s, first_s, last_s) "
                         "VALUES (?, ?, ?, ?, ?, ?)", _line_times(read_csv(brt_dir / "line_times.csv"), brt_stops, routes))
    return {"lines": len(lines), "stations": len(stations), "routes": len(routes), "route_stops": len(stops) + len(brt_stops)}

"""Command line entry point:  python -m metro_tools <command>

Typical flow:
  fetch-osm      download lines/stations from OpenStreetMap -> data/seed/*.csv
  layout         compute the schematic map (data/seed/schematic.csv) after fetch-osm
  pull           copy exported files from a USB-connected phone (adb) to data/incoming
  update         load-seed + import + label + promote + export-app in one go
  devices        list devices / set a device's role (e.g. make your phone 'admin')
  report         what the master database currently knows
  review         timeline of a ride: detections, the user's answers, gaps, problems
  simulate       simulated rides from the timetable and the known cells (data/simulated)
"""

import argparse
import os
import shutil
import subprocess
import sys
from pathlib import Path

from . import app_export, basemap, boundaries, brt, db, diagram, intake, labeling, osm, paths, promote, review, schematic, seed, simulate, timetable

PHONE_EXPORT_DIR = "/sdcard/Android/data/ir.metromax/files/exports"


def cmd_fetch_osm(args) -> None:
    if not args.offline:
        osm.fetch()
    counts = seed.write_seed_from_osm(osm.parse())
    print(f"seed written to {paths.SEED}: {counts}")


def cmd_fetch_boundaries(args) -> None:
    from . import cities
    city = cities.of(args.city)
    boundaries.fetch(city)
    print(boundaries.build(city))


def cmd_fetch_brt(args) -> None:
    raw = brt.RAW_FILE if args.offline and brt.RAW_FILE.exists() else brt.fetch()
    osm_lines = brt.parse(raw)
    print(f"BRT OSM: {len(osm_lines)} lines, {sum(len(l.stops) for l in osm_lines)} stops")
    # The city's own GIS layer (data/official/brt_stops_mytehran.json) first, OSM fills in.
    official = brt.parse_official()
    print(f"BRT official: {len(official)} lines, {sum(len(l.stops) for l in official)} stations")
    lines = brt.apply_guide(brt.combine(official, osm_lines), seed.read_csv(brt.SEED_DIR / brt.GUIDE_CSV))
    stops = [s for l in lines for s in l.stops]
    print(f"BRT: {len(lines)} lines, {len(stops)} stops, {sum(s.located for s in stops)} with a position")
    print(f"BRT seed written: {brt.write_seed(lines)}")
    cmd_repair_brt(args)


def cmd_repair_brt(args) -> None:
    from . import brt_repair
    report = brt_repair.repair(fetch=not getattr(args, "offline", True))
    for key, items in report.items():
        print(f"BRT repair - {key}: {len(items)}" + ("  " + "; ".join(items) if items else ""))


def cmd_fetch_basemap(args) -> None:
    from . import cities
    city = cities.of(args.city)
    for layer, values, _ in basemap.LAYERS:
        if args.layers and layer not in args.layers:
            continue
        # Tiles small enough for the public servers; the minor streets are many, so more tiles.
        # Other cities are a fraction of Tehran's box: fewer tiles.
        rows, cols = ((6, 8) if layer == "minor" else (3, 5)) if city is cities.TEHRAN else ((3, 3) if layer == "minor" else (1, 2))
        basemap.fetch(layer, values, rows, cols, city=city)
    basemap.fetch_places(city)
    print(f"basemap packed ({city.slug}): {basemap.build(city)}")


def cmd_pbf_courses(args) -> None:
    from . import pbf_courses
    print(f"courses from pbf: {pbf_courses.run(args.pbf, args.write)}")


def cmd_gps_report(args) -> None:
    from . import gps_report
    with db.connect() as conn:
        print(f"gps report -> {gps_report.OUT}: {gps_report.build(conn)}")


def cmd_basemap_pbf(args) -> None:
    from . import pbf_basemap
    for slug, counts in pbf_basemap.run(args.pbf, args.city, args.install, args.borders).items():
        print(f"basemap from pbf ({slug}): {counts}")


def cmd_basemap_english(args) -> None:
    """Reviewed table first, then OSM name:en, on the existing packed maps. Roads stay."""
    from . import cities
    chosen = list(cities.ALL) if args.city == "all" else [cities.of(args.city)]
    raw_root = paths.REPO / "work" / "debug8-basemap-places"
    for city in chosen:
        dest = raw_root / f"{city.slug}.json"
        if args.refresh:
            basemap.fetch_places(city, out=dest, refresh=True)
        counts = basemap.apply_english(city, dest if dest.exists() else None)
        print(f"basemap english ({city.slug}): {counts}")


def cmd_fetch_tracks(args) -> None:
    print(f"metro tracks: {basemap.fetch_tracks()}")


def cmd_osm_course(args) -> None:
    from . import osm_course
    osm_course.run(args.line, args.relation, args.fetch, args.write)


def cmd_import_neshan(args) -> None:
    from . import neshan_import
    neshan_import.run(args.stations, args.lines, args.write)


def cmd_layout(args) -> None:
    with db.connect(args.db) as conn:
        seed.load_seed(conn)                       # layout works on the current seed
        geo, edges, triples = schematic.load_network(conn)
        traced = None if args.auto else diagram.load_layout()
        if traced:
            result = diagram.build(conn, traced)
            for w in result.warnings:
                print(f"warning: {w}")
            pos, bends = result.positions, result.bends
            print(f"traced layout ({diagram.LAYOUT_JSON}): {len(pos)} stations, {len(bends)} bend points")
        else:
            pos, bends = schematic.layout(geo, edges, triples), []
            print(f"automatic layout")
        print(f"layout quality: {schematic.quality(pos, edges)}")
        print(f"written {schematic.write_csv(pos)} and {diagram.write_bends_csv(bends)}")
        if args.preview:
            schematic.render_preview(conn, pos, Path(args.preview), bends=bends)
            print(f"preview {args.preview}")
        seed.load_seed(conn)


def cmd_load_seed(args) -> None:
    with db.connect(args.db) as conn:
        print(f"seed loaded: {seed.load_seed(conn)}")
        print(f"BRT stations placed on the map: {brt.layout(conn)}")
        if timetable.official.TIMETABLE_CSV.exists():
            print(f"timetable: {timetable.build(conn)}")
        from . import city_schedule
        print(f"other cities' estimated timetable: {city_schedule.build(conn)}")


def cmd_import(args) -> None:
    with db.connect(args.db) as conn:
        if args.files:
            results = [intake.import_file(conn, Path(f)) for f in args.files]
        else:
            results = intake.import_incoming(conn)
    if not results:
        print(f"nothing to import (put exported files in {paths.INCOMING})")
    for r in results:
        print(f"{r.file}: {r.status}  sessions={r.sessions} scans={r.scans} cells={r.cells} marks={r.marks} "
              f"events={r.events}"
              + (f"  skipped={r.skipped}" if r.skipped else ""))


def cmd_label(args) -> None:
    with db.connect(args.db) as conn:
        # BRT stations marked on rides get their GPS position first: the gps labels need it.
        placed = brt.place_from_marks(conn)
        if placed:
            print(f"BRT stations placed from GPS-marked rides: {placed}")
        stats = labeling.run(conn)
    print(f"labels: sessions={stats.sessions} {dict(stats.labels)} dropped_marks={stats.dropped_marks}")


def cmd_promote(args) -> None:
    with db.connect(args.db) as conn:
        stats = promote.run(conn)
    print(f"cells: {dict(stats.cells)}  neighbours: {dict(stats.neighbors)}  devices updated: {stats.devices_updated}")


def cmd_export_app(args) -> None:
    with db.connect(args.db) as conn:
        info = app_export.build(conn)
    print(f"app database -> {paths.APP_DB}: {info}")
    src = paths.SEED / "station_search_aliases.csv"
    dst = paths.ANDROID_APP / "src" / "main" / "assets" / "station_search_aliases.csv"
    if src.exists():
        shutil.copyfile(src, dst)
        print(f"search aliases -> {dst}")


def _adb() -> str:
    for env in ("ANDROID_HOME", "ANDROID_SDK_ROOT"):
        root = os.environ.get(env)
        if root:
            exe = Path(root) / "platform-tools" / ("adb.exe" if os.name == "nt" else "adb")
            if exe.exists():
                return str(exe)
    found = shutil.which("adb")
    if not found:
        raise SystemExit("adb not found: set ANDROID_HOME or add platform-tools to PATH")
    return found


def cmd_pull(args) -> None:
    adb = _adb()
    listing = subprocess.run([adb, "shell", "ls", PHONE_EXPORT_DIR], capture_output=True, text=True)
    names = [n.strip() for n in listing.stdout.split() if n.strip().endswith(".json")]
    if listing.returncode != 0 or not names:
        print(f"no export files on the phone ({PHONE_EXPORT_DIR}); use Settings > Export in the app first")
        return
    paths.INCOMING.mkdir(parents=True, exist_ok=True)
    known = {p.name for p in paths.PROCESSED.glob("*")} if paths.PROCESSED.exists() else set()
    for name in names:
        if name in known:
            continue
        subprocess.run([adb, "pull", f"{PHONE_EXPORT_DIR}/{name}", str(paths.INCOMING / name)], check=True,
                       capture_output=True)
        print(f"pulled {name}")


def cmd_update(args) -> None:
    cmd_load_seed(args)
    args.files = []
    cmd_import(args)
    # Two rounds: mappings verified in round 1 enable sandwich labels in round 2.
    for _ in range(2):
        cmd_label(args)
        cmd_promote(args)
    cmd_export_app(args)


def cmd_review(args) -> None:
    with db.connect(args.db) as conn:
        if args.all:
            ids = [r[0] for r in conn.execute("SELECT id FROM session ORDER BY started_at")]
        else:
            sid = review.find_session(conn, args.session)
            ids = [sid] if sid else []
        if not ids:
            print("no such session")
        for sid in ids:
            print("\n".join(review.review(conn, sid)))
            print()


def cmd_simulate(args) -> None:
    simulate.run(args.count, args.seed, args.noise, args.pattern)


def cmd_devices(args) -> None:
    with db.connect(args.db) as conn:
        if args.set_role:
            device, role = args.set_role
            cur = conn.execute("UPDATE device SET role = ? WHERE hash LIKE ? || '%'", (role, device))
            conn.commit()
            print(f"updated {cur.rowcount} device(s)")
        for r in conn.execute("SELECT hash, role, trust, model, agreed, disagreed FROM device ORDER BY last_seen DESC"):
            print(f"{r['hash']}  role={r['role']:<8} trust={r['trust']:.2f}  agreed={r['agreed']} "
                  f"disagreed={r['disagreed']}  {r['model'] or ''}")


def cmd_report(args) -> None:
    with db.connect(args.db) as conn:
        q = lambda sql: conn.execute(sql).fetchall()
        print("reference:", {t: q(f"SELECT COUNT(*) FROM {t}")[0][0] for t in ("line", "station", "route", "route_stop")})
        print("intake:   ", {t: q(f"SELECT COUNT(*) FROM {t}")[0][0]
                             for t in ("device", "import_batch", "session", "scan", "scan_cell", "mark", "label")})
        print("cells:    ", dict(q("SELECT status, COUNT(*) FROM cell_station GROUP BY status")))
        print("neighbours:", dict(q("SELECT status, COUNT(*) FROM neighbor_station GROUP BY status")))
        rows = q("""SELECT st.name_fa, cs.mcc || '-' || cs.mnc AS op, COUNT(*) AS n
                    FROM cell_station cs JOIN station st ON st.id = cs.station_id
                    WHERE cs.status = 'verified' GROUP BY st.id, op ORDER BY st.name_fa""")
        if rows:
            print("verified cells per station/operator:")
            for r in rows:
                print(f"  {r['name_fa']:<30} {r['op']:<8} {r['n']}")
        conflicts = q("""SELECT cs.mcc, cs.mnc, cs.rat, cs.cid, st.name_fa, cs.share FROM cell_station cs
                         JOIN station st ON st.id = cs.station_id WHERE cs.status = 'conflict'""")
        if conflicts:
            print("conflicts (review manually):")
            for r in conflicts:
                print(f"  {r[0]}-{r[1]} {r[2]} cid={r[3]} -> {r[4]} share={r[5]:.2f}")


def main(argv=None) -> int:
    parser = argparse.ArgumentParser(prog="metro_tools", description=__doc__,
                                     formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--db", type=Path, default=paths.MASTER_DB,
                        help=f"master database file (default: {paths.MASTER_DB})")
    sub = parser.add_subparsers(dest="command", required=True)

    p = sub.add_parser("fetch-osm", help="download OSM data and (re)write data/seed/*.csv")
    p.add_argument("--offline", action="store_true", help="reuse the last downloaded raw file")
    p.set_defaults(func=cmd_fetch_osm)

    p = sub.add_parser("fetch-brt", help="download Tehran BRT from OSM and (re)write data/seed/brt/*.csv")
    p.add_argument("--offline", action="store_true", help="reuse the last download (data/osm/raw/brt.json)")
    p.set_defaults(func=cmd_fetch_brt)
    p = sub.add_parser("fetch-boundaries", help="province and city borders from OSM -> the app's boundaries.bin")
    p.add_argument("--city", default="tehran", help="tehran (default), mashhad, isfahan, shiraz, tabriz")
    p.set_defaults(func=cmd_fetch_boundaries)
    p = sub.add_parser("fetch-basemap", help="a city's roads and place names from OSM -> the app's map file (--city)")
    p.add_argument("layers", nargs="*", help="only these layers (major secondary tertiary minor)")
    p.add_argument("--city", default="tehran", help="tehran (default), mashhad, isfahan, shiraz, tabriz")
    p.set_defaults(func=cmd_fetch_basemap)
    p = sub.add_parser("pbf-courses", help="real course of straight/missing Tehran hops from the lines' OSM relations in a .osm.pbf")
    p.add_argument("pbf")
    p.add_argument("--write", action="store_true", help="write the filled hops to data/seed/geo_tracks_osm.csv")
    p.set_defaults(func=cmd_pbf_courses)
    sub.add_parser("gps-report", help="GPS vs the labelled station near ground-level platforms -> work/gps_report.md").set_defaults(func=cmd_gps_report)
    p = sub.add_parser("basemap-pbf", help="every city's street map from a local OSM extract (.osm.pbf) -> work/basemap_pbf")
    p.add_argument("pbf")
    p.add_argument("--city", nargs="*", help="only these cities (default: all)")
    p.add_argument("--install", action="store_true", help="also copy the maps over the app's assets")
    p.add_argument("--borders", action="store_true", help="also each city's own border (not Tehran's) -> its borders asset")
    p.set_defaults(func=cmd_basemap_pbf)
    p = sub.add_parser("basemap-english", help="add reviewed English place labels to the packed city maps; roads stay")
    p.add_argument("--city", default="all", help="all (default), tehran, mashhad, isfahan, shiraz, tabriz")
    p.add_argument("--refresh", action="store_true", help="ask Overpass again even if work/debug8-basemap-places already has the city")
    p.set_defaults(func=cmd_basemap_english)
    sub.add_parser("fetch-tracks", help="the real course of the metro tracks from OSM -> data/seed/geo_tracks.csv").set_defaults(func=cmd_fetch_tracks)
    p = sub.add_parser("import-neshan", help="owner's station/line file: Tehran positions and courses, other cities' seed")
    p.add_argument("stations")
    p.add_argument("lines")
    p.add_argument("--write", action="store_true", help="write the seed (default: only the match report)")
    p.set_defaults(func=cmd_import_neshan)
    p = sub.add_parser("osm-course", help="one line's course from an OSM route relation (geo_tracks_osm.csv, over the owner's)")
    p.add_argument("line")
    p.add_argument("relation", type=int)
    p.add_argument("--fetch", action="store_true", help="download the relation from Overpass first")
    p.add_argument("--write", action="store_true")
    p.set_defaults(func=cmd_osm_course)
    p = sub.add_parser("layout", help=f"map layout from data/seed/{diagram.LAYOUT_JSON} (or --auto)")
    p.add_argument("--preview", metavar="PNG", help="also render a preview image (needs Pillow)")
    p.add_argument("--auto", action="store_true", help="ignore the traced layout; compute one (~20 s)")
    p.set_defaults(func=cmd_layout)

    sub.add_parser("repair-brt", help="fill BRT positions from real sources and fix the stop order (offline)").set_defaults(func=cmd_repair_brt)
    sub.add_parser("load-seed", help="load data/seed/*.csv into the master DB").set_defaults(func=cmd_load_seed)
    sub.add_parser("pull", help="copy exported files from the phone via adb").set_defaults(func=cmd_pull)

    p = sub.add_parser("import", help="import exported files (default: everything in data/incoming)")
    p.add_argument("files", nargs="*")
    p.set_defaults(func=cmd_import)

    sub.add_parser("label", help="infer the station of each scan").set_defaults(func=cmd_label)
    sub.add_parser("promote", help="build cell->station mappings and statuses").set_defaults(func=cmd_promote)
    sub.add_parser("export-app", help="write the app's assets/database/metro.db").set_defaults(func=cmd_export_app)
    sub.add_parser("update", help="load-seed, import, label, promote, export-app").set_defaults(func=cmd_update)

    p = sub.add_parser("devices", help="list devices or change a role")
    p.add_argument("--set-role", nargs=2, metavar=("HASH_PREFIX", "ROLE"),
                   help="ROLE is one of user, trusted, admin, blocked")
    p.set_defaults(func=cmd_devices)

    sub.add_parser("report", help="summary of the master DB").set_defaults(func=cmd_report)

    p = sub.add_parser("review", help="timeline and detection accuracy of a session (default: the latest)")
    p.add_argument("session", nargs="?", help="session id prefix")
    p.add_argument("--all", action="store_true", help="review every session")
    p.set_defaults(func=cmd_review)

    p = sub.add_parser("simulate", help="simulated rides from the timetable and the known cells -> data/simulated (no phone needed)")
    p.add_argument("--count", type=int, default=1, help="how many rides (default 1)")
    p.add_argument("--seed", type=int, default=1, help="the same seed gives the same ride")
    p.add_argument("--noise", type=float, default=0.0, help="0..1: lost scans, unknown cells, weak signal")
    p.add_argument("--pattern", type=int, default=None, help="timetable pattern id (default: the longest)")
    p.set_defaults(func=cmd_simulate)

    args = parser.parse_args(argv)
    args.func(args)
    return 0


if __name__ == "__main__":
    if hasattr(sys.stdout, "reconfigure"):
        sys.stdout.reconfigure(encoding="utf-8")
    sys.exit(main())

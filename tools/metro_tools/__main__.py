"""Command line entry point:  python -m metro_tools <command>

Typical flow:
  fetch-osm      download lines/stations from OpenStreetMap -> data/seed/*.csv
  layout         compute the schematic map (data/seed/schematic.csv) after fetch-osm
  pull           copy exported files from a USB-connected phone (adb) to data/incoming
  update         load-seed + import + label + promote + export-app in one go
  devices        list devices / set a device's role (e.g. make your phone 'admin')
  report         what the master database currently knows
  review         timeline of a ride: detections, the user's answers, gaps, problems
"""

import argparse
import os
import shutil
import subprocess
import sys
from pathlib import Path

from . import app_export, basemap, boundaries, brt, db, diagram, intake, labeling, osm, paths, promote, review, schematic, seed, timetable

PHONE_EXPORT_DIR = "/sdcard/Android/data/ir.metroyab/files/exports"


def cmd_fetch_osm(args) -> None:
    if not args.offline:
        osm.fetch()
    counts = seed.write_seed_from_osm(osm.parse())
    print(f"seed written to {paths.SEED}: {counts}")


def cmd_fetch_boundaries(args) -> None:
    boundaries.fetch()
    print(boundaries.build())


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
    for layer, values, _ in basemap.LAYERS:
        if args.layers and layer not in args.layers:
            continue
        # Tiles small enough for the public servers; the minor streets are many, so more tiles.
        rows, cols = (6, 8) if layer == "minor" else (3, 5)
        basemap.fetch(layer, values, rows, cols)
    basemap.fetch_places()
    print(f"basemap packed: {basemap.build()}")


def cmd_fetch_tracks(args) -> None:
    print(f"metro tracks: {basemap.fetch_tracks()}")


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
    p.set_defaults(func=cmd_fetch_boundaries)
    p = sub.add_parser("fetch-basemap", help="Tehran's roads and place names from OSM -> the app's map file")
    p.add_argument("layers", nargs="*", help="only these layers (major secondary tertiary minor)")
    p.set_defaults(func=cmd_fetch_basemap)
    sub.add_parser("fetch-tracks", help="the real course of the metro tracks from OSM -> data/seed/geo_tracks.csv").set_defaults(func=cmd_fetch_tracks)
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

    args = parser.parse_args(argv)
    args.func(args)
    return 0


if __name__ == "__main__":
    if hasattr(sys.stdout, "reconfigure"):
        sys.stdout.reconfigure(encoding="utf-8")
    sys.exit(main())

"""Imports the owner's station/line file (Neshan export: work/metro-stations-location.csv + metro-lines-location.geojson).

Tehran and Karaj: the stations are matched to ours (ids never change: cells, rides and the timetable key on them);
matched stations take the file's position and every hop takes the course cut out of its line's real geometry
(geo_tracks.csv is rebuilt). Other cities (Mashhad, Isfahan, Shiraz, Tabriz) get a seed of their own in
data/seed/cities/<slug>/ with fixed id ranges. Surface status is never guessed (stays underground = GPS share 0).

    python -m metro_tools import-neshan <stations.csv> <lines.geojson> [--write]
Without --write it only prints the match report.
"""
from __future__ import annotations

import csv
import json
import re
from pathlib import Path

from . import paths
from .osm import distance_m

SEED = paths.SEED

#: City slug -> (first station id, network name, Persian city name, English name). Tehran keeps its own seed.
CITIES = {
    "mashhad": (1001, "متروی مشهد", "مشهد", "Mashhad"),
    "isfahan": (2001, "متروی اصفهان", "اصفهان", "Isfahan"),
    "shiraz": (3001, "متروی شیراز", "شیراز", "Shiraz"),
    "tabriz": (4001, "متروی تبریز", "تبریز", "Tabriz"),
}

#: The file's Tehran line slug -> our line id.
TEHRAN_LINES = {
    "tehran/line-1": "tehran-1", "tehran/line-1-parand": "tehran-1p", "tehran/line-2": "tehran-2",
    "tehran/line-3": "tehran-3", "tehran/line-4": "tehran-4", "tehran/line-4-forodgah": "tehran-4m",
    "tehran/line-5": "tehran-5", "tehran/line-6": "tehran-6", "tehran/line-7": "tehran-7", "karaj/line-2": "karaj-2",
}

#: Branches the file draws as part of their main line: their hops are cut from the main line's course (the Hashtgerd
#: line, Golshahr - Mamut - Hashtgerd, is in the file's line 5).
BRANCH_OF = {"tehran-1p": "tehran-1", "tehran-5g": "tehran-5"}

_ARABIC = str.maketrans({"ي": "ی", "ك": "ک", "ة": "ه", "أ": "ا", "إ": "ا", "آ": "ا", "ۀ": "ه", "ؤ": "و",
                         "۰": "0", "۱": "1", "۲": "2", "۳": "3", "۴": "4", "۵": "5", "۶": "6", "۷": "7", "۸": "8", "۹": "9"})
_DROP = re.compile(r"\(.*?\)|\b(شهید|میدان|ایستگاه|مترو|دانشگاه|حضرت|امام|ره|ع)\b|[\s‌\-_،,.]")


def norm(name: str) -> str:
    return _DROP.sub("", name.translate(_ARABIC))


def read(path: Path) -> list[dict]:
    with open(path, encoding="utf-8-sig") as f:
        return list(csv.DictReader(f))


def write(path: Path, fields: list[str], rows: list[dict]) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="") as f:
        w = csv.DictWriter(f, fieldnames=fields, lineterminator="\n")
        w.writeheader()
        w.writerows(rows)


def load_file(stations_csv: Path, lines_geojson: Path):
    rows = read(stations_csv)
    st = {}
    for r in rows:
        st[r["شناسه ایستگاه"]] = {
            "id": r["شناسه ایستگاه"], "name": r["نام ایستگاه"].strip(), "lat": float(r["عرض جغرافیایی"]),
            "lon": float(r["طول جغرافیایی"]), "lines": [x.strip() for x in r["شناسه خطوط"].split("|") if x.strip()],
            "nets": [x.strip() for x in r["شناسه شبکه‌های قابل فیلتر"].split("|") if x.strip()],
            "linked": r.get("شناسه ایستگاه متصل", "").strip(),
        }
    feats = json.load(open(lines_geojson, encoding="utf-8-sig"))["features"]
    return st, feats


# ---------------------------------------------------------------- geometry
def _xy(lat, lon, lat0):
    import math
    return lon * 111_320.0 * math.cos(math.radians(lat0)), lat * 110_540.0


def project(line: list[tuple[float, float]], lat: float, lon: float) -> tuple[float, int, tuple[float, float], float]:
    """(distance along the line in m, segment index, the projected point (lat, lon), offset in m)."""
    lat0 = line[0][0]
    px, py = _xy(lat, lon, lat0)
    best = (1e18, 0, line[0], 0.0, 0.0)
    along = 0.0
    for i in range(len(line) - 1):
        ax, ay = _xy(*line[i], lat0)
        bx, by = _xy(*line[i + 1], lat0)
        dx, dy = bx - ax, by - ay
        L2 = dx * dx + dy * dy
        t = 0.0 if L2 == 0 else max(0.0, min(1.0, ((px - ax) * dx + (py - ay) * dy) / L2))
        qx, qy = ax + t * dx, ay + t * dy
        d = ((px - qx) ** 2 + (py - qy) ** 2) ** 0.5
        seg = L2 ** 0.5
        if d < best[0]:
            q = (line[i][0] + t * (line[i + 1][0] - line[i][0]), line[i][1] + t * (line[i + 1][1] - line[i][1]))
            best = (d, i, q, along + t * seg, t)
        along += seg
    return best[3], best[1], best[2], best[0]


def cut(line: list[tuple[float, float]], a: tuple[float, float], b: tuple[float, float]) -> tuple[list, float]:
    """The part of [line] between the projections of a and b, ordered a -> b; and the larger offset of the two."""
    pa, ia, qa, da = project(line, *a)
    pb, ib, qb, db = project(line, *b)
    if pa <= pb:
        pts = [qa] + line[ia + 1: ib + 1] + [qb]
    else:
        pts = [qa] + line[ib + 1: ia + 1][::-1] + [qb]
    out = []
    for p in pts:
        if not out or abs(out[-1][0] - p[0]) > 1e-7 or abs(out[-1][1] - p[1]) > 1e-7:
            out.append(p)
    return out, max(da, db)


def simplify(pts: list, tol_m: float = 2.0) -> list:
    """Douglas-Peucker in metres (keeps the ends)."""
    if len(pts) < 3:
        return pts
    lat0 = pts[0][0]
    xy = [_xy(*p, lat0) for p in pts]

    def rec(i, j, keep):
        ax, ay = xy[i]
        bx, by = xy[j]
        dx, dy = bx - ax, by - ay
        L = (dx * dx + dy * dy) ** 0.5 or 1e-9
        far, k = 0.0, -1
        for m in range(i + 1, j):
            px, py = xy[m]
            d = abs(dy * (px - ax) - dx * (py - ay)) / L
            if d > far:
                far, k = d, m
        if far > tol_m:
            keep.add(k)
            rec(i, k, keep)
            rec(k, j, keep)

    keep = {0, len(pts) - 1}
    rec(0, len(pts) - 1, keep)
    return [pts[i] for i in sorted(keep)]


# ---------------------------------------------------------------- Tehran / Karaj
def match_tehran(st: dict) -> tuple[dict, list[str]]:
    """file id -> our id, and report lines."""
    ours = read(SEED / "stations.csv") + read(SEED / "karaj" / "stations.csv")
    for r in read(SEED / "station_names.csv"):
        for o in ours:
            if o["id"] == r["id"]:
                o.setdefault("alias", r["name_fa"])
    by_norm: dict[str, list[dict]] = {}
    for o in ours:
        inner = re.findall(r"\((.*?)\)", o["name_fa"])
        for n in {norm(o["name_fa"]), norm(o.get("alias", ""))} | {norm(x) for x in inner} - {""}:
            by_norm.setdefault(n, []).append(o)
    out, report = {}, []
    theirs = [s for s in st.values() if {"tehran", "karaj"} & set(s["nets"])]
    for s in theirs:
        cands = by_norm.get(norm(s["name"]), [])
        located = [o for o in cands if o["lat"]]
        best = min(located, key=lambda o: distance_m(s["lat"], s["lon"], float(o["lat"]), float(o["lon"])), default=None)
        if best is None or distance_m(s["lat"], s["lon"], float(best["lat"]), float(best["lon"])) > 1500:
            near = [o for o in ours if o["lat"]]
            nb = min(near, key=lambda o: distance_m(s["lat"], s["lon"], float(o["lat"]), float(o["lon"])))
            d = distance_m(s["lat"], s["lon"], float(nb["lat"]), float(nb["lon"]))
            if d <= 300:
                best = nb
                report.append(f"by position ({d:.0f} m): {s['name']} -> {nb['id']} {nb['name_fa']}")
            else:
                report.append(f"NOT MATCHED: {s['name']} ({s['lat']:.5f},{s['lon']:.5f}) nearest {nb['name_fa']} {d:.0f} m")
                continue
        if int(best["id"]) in out.values():
            report.append(f"DUPLICATE: {s['name']} -> {best['id']} {best['name_fa']} (already taken)")
            continue
        out[s["id"]] = int(best["id"])
    return out, report


def tehran_tracks(st: dict, feats: list, match: dict) -> tuple[list[dict], list[str]]:
    """geo_tracks rows for every hop of our Tehran/Karaj routes whose line exists in the file."""
    ours = {int(o["id"]): o for o in read(SEED / "stations.csv") + read(SEED / "karaj" / "stations.csv")}
    pos = {sid: (st[fid]["lat"], st[fid]["lon"]) for fid, sid in match.items()}
    for sid, o in ours.items():
        if sid not in pos and o["lat"]:
            pos[sid] = (float(o["lat"]), float(o["lon"]))
    geoms = {}
    for f in feats:
        slug = f["properties"]["source_url"].rsplit("/metro/", 1)[-1] if "/metro/" in f["properties"]["source_url"] else ""
        if f["properties"].get("network_slug") == "karaj" and f["properties"]["name"] == "خط ۲ کرج":
            slug = "karaj/line-2"
        elif f["properties"].get("parent_line_id"):
            continue  # Karaj's part of line 5: line 5's own geometry already covers it.
        line = TEHRAN_LINES.get(slug)
        if line:
            geoms[line] = [(c[1], c[0]) for c in f["geometry"]["coordinates"]]
    routes = {r["id"]: r["line_id"] for r in read(SEED / "routes.csv") + read(SEED / "karaj" / "routes.csv")}
    seqs: dict[str, list[int]] = {}
    for r in sorted(read(SEED / "route_stops.csv") + read(SEED / "karaj" / "route_stops.csv"), key=lambda r: (r["route_id"], int(r["seq"]))):
        seqs.setdefault(r["route_id"], []).append(int(r["station_id"]))
    hops = set()
    for rid, ids in seqs.items():
        for a, b in zip(ids, ids[1:]):
            hops.add((routes[rid], min(a, b), max(a, b)))
    rows, report = [], []
    for line, a, b in sorted(hops):
        g = geoms.get(line) or geoms.get(BRANCH_OF.get(line, ""))
        if g is None or a not in pos or b not in pos:
            report.append(f"no course: {line} {a}-{b}")
            continue
        pts, off = cut(g, pos[a], pos[b])
        if off > 400:
            report.append(f"far from its line ({off:.0f} m): {line} {ours[a]['name_fa']} - {ours[b]['name_fa']}")
            continue
        for n, (la, lo) in enumerate(simplify(pts)):
            rows.append({"line_id": line, "station_a": a, "station_b": b, "seq": n, "lat": f"{la:.6f}", "lon": f"{lo:.6f}"})
    # Hops the file has no course for (lines not open yet, Karaj's unopened part) keep the course they had.
    done = {(r["line_id"], r["station_a"], r["station_b"]) for r in rows}
    kept = [r for r in read(SEED / "geo_tracks.csv")
            if (r["line_id"], int(r["station_a"]), int(r["station_b"])) not in done]
    report.append(f"kept from the old courses: {len({(r['line_id'], r['station_a'], r['station_b']) for r in kept})} hops")
    return rows + kept, report


# ---------------------------------------------------------------- other cities
def city_seed(slug: str, st: dict, feats: list) -> dict[str, list[dict]]:
    first, network, _, _ = CITIES[slug]
    mine = sorted((s for s in st.values() if slug in s["nets"]), key=lambda s: s["id"])
    feats = [f for f in feats if f["properties"].get("network_slug") == slug]
    # Stable ids: ordered by line, then the line's own order, so a re-import gives the same numbers.
    order: list[str] = []
    for f in sorted(feats, key=lambda f: f["properties"]["source_url"]):
        for fid in f["properties"]["station_ids_in_list_order"]:
            if fid not in order:
                order.append(fid)
    order += [s["id"] for s in mine if s["id"] not in order]
    ids = {fid: first + i for i, fid in enumerate(order)}
    stations = [{"id": ids[fid], "name_fa": st[fid]["name"], "name_en": "", "lat": f"{st[fid]['lat']:.6f}",
                 "lon": f"{st[fid]['lon']:.6f}", "underground": "", "osm_ids": ""} for fid in order]
    lines, routes, stops, tracks = [], [], [], []
    for f in sorted(feats, key=lambda f: f["properties"]["source_url"]):
        p = f["properties"]
        ref = p["source_url"].rstrip("/").rsplit("line-", 1)[-1]
        lid = f"{slug}-{ref}"
        lines.append({"id": lid, "ref": ref, "network": network, "name_fa": f"خط {ref.translate(str.maketrans('0123456789', '۰۱۲۳۴۵۶۷۸۹'))}",
                      "name_en": f"Line {ref}", "color": p["color"].upper()})
        geom = [(c[1], c[0]) for c in f["geometry"]["coordinates"]]
        seq = [ids[x] for x in p["station_ids_in_list_order"]]
        # Order the stations along the real course (the list order of the file is not always the line's order).
        along = {sid: project(geom, float(stations[sid - first]["lat"]), float(stations[sid - first]["lon"]))[0] for sid in seq}
        seq.sort(key=along.get)
        a, b = stations[seq[0] - first]["name_fa"], stations[seq[-1] - first]["name_fa"]
        for rid, s, to in ((f"{lid}:a", seq, b), (f"{lid}:b", seq[::-1], a)):
            routes.append({"id": rid, "line_id": lid, "osm_id": "", "name_fa": f"به سمت {to}", "name_en": ""})
            stops += [{"route_id": rid, "seq": n, "station_id": x, "service": 1} for n, x in enumerate(s)]
        for x, y in zip(seq, seq[1:]):
            lo, hi = min(x, y), max(x, y)
            pts, _ = cut(geom, (float(stations[lo - first]["lat"]), float(stations[lo - first]["lon"])),
                         (float(stations[hi - first]["lat"]), float(stations[hi - first]["lon"])))
            tracks += [{"line_id": lid, "station_a": lo, "station_b": hi, "seq": n, "lat": f"{la:.6f}", "lon": f"{lo_:.6f}"}
                       for n, (la, lo_) in enumerate(simplify(pts))]
    return {"stations": stations, "lines": lines, "routes": routes, "route_stops": stops, "geo_tracks": tracks}


def keep_english(slug: str, city: dict[str, list[dict]]) -> None:
    """A re-import rewrites the city seed; keep any English names already filled in."""
    folder = SEED / "cities" / slug
    old_stations = {
        int(r["id"]): r.get("name_en", "")
        for r in (read(folder / "stations.csv") if (folder / "stations.csv").exists() else [])
    }
    old_routes = {
        r["id"]: r.get("name_en", "")
        for r in (read(folder / "routes.csv") if (folder / "routes.csv").exists() else [])
    }
    by_id = {int(s["id"]): s for s in city["stations"]}
    for station in city["stations"]:
        kept = (old_stations.get(int(station["id"])) or "").strip()
        if kept:
            station["name_en"] = kept
    stops = {}
    for stop in city["route_stops"]:
        stops.setdefault(stop["route_id"], []).append(stop)
    for route in city["routes"]:
        kept = (old_routes.get(route["id"]) or "").strip()
        if kept:
            route["name_en"] = kept
            continue
        seq = sorted(stops.get(route["id"], []), key=lambda s: int(s["seq"]))
        if not seq:
            continue
        terminus = by_id.get(int(seq[-1]["station_id"]))
        en = (terminus or {}).get("name_en", "").strip()
        if en:
            route["name_en"] = f"towards {en}"


FIELDS = {
    "stations": ["id", "name_fa", "name_en", "lat", "lon", "underground", "osm_ids"],
    "lines": ["id", "ref", "network", "name_fa", "name_en", "color"],
    "routes": ["id", "line_id", "osm_id", "name_fa", "name_en"],
    "route_stops": ["route_id", "seq", "station_id", "service"],
    "geo_tracks": ["line_id", "station_a", "station_b", "seq", "lat", "lon"],
}


def run(stations_csv: str, lines_geojson: str, write_files: bool) -> None:
    st, feats = load_file(Path(stations_csv), Path(lines_geojson))
    match, report = match_tehran(st)
    ours = {int(o["id"]): o for o in read(SEED / "stations.csv") + read(SEED / "karaj" / "stations.csv")}
    moved = []
    for fid, sid in match.items():
        o = ours[sid]
        if o["lat"]:
            d = distance_m(st[fid]["lat"], st[fid]["lon"], float(o["lat"]), float(o["lon"]))
            if d > 150:
                moved.append(f"moves {d:.0f} m: {sid} {o['name_fa']}")
    unmatched_ours = [f"{sid} {o['name_fa']}" for sid, o in ours.items() if sid not in match.values()]
    tracks, treport = tehran_tracks(st, feats, match)
    print(f"Tehran/Karaj: {len(match)} of the file's stations matched")
    for x in report + moved + treport:
        print("  " + x)
    print(f"  ours not in the file ({len(unmatched_ours)}): " + "، ".join(unmatched_ours))
    print(f"  tracks: {len({(r['line_id'], r['station_a'], r['station_b']) for r in tracks})} hops")
    cities = {slug: city_seed(slug, st, feats) for slug in CITIES}
    for slug, c in cities.items():
        keep_english(slug, c)
        print(f"{slug}: {len(c['stations'])} stations, {len(c['lines'])} lines, "
              f"{len({(r['line_id'], r['station_a'], r['station_b']) for r in c['geo_tracks']})} hops")
    if not write_files:
        return
    for name, rows, path in (("stations", read(SEED / "stations.csv"), SEED / "stations.csv"),
                             ("stations", read(SEED / "karaj" / "stations.csv"), SEED / "karaj" / "stations.csv")):
        back = {sid: fid for fid, sid in match.items()}
        for r in rows:
            fid = back.get(int(r["id"]))
            if fid:
                r["lat"], r["lon"] = f"{st[fid]['lat']:.6f}", f"{st[fid]['lon']:.6f}"
        write(path, FIELDS[name], rows)
    write(SEED / "geo_tracks.csv", FIELDS["geo_tracks"], tracks)
    for slug, c in cities.items():
        for name, rows in c.items():
            write(SEED / "cities" / slug / f"{name}.csv", FIELDS[name], rows)
    print("written")

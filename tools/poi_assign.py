"""Assign every Poi row to the nearest current BRT platform and Tehran metro station.

  python tools/poi_assign.py [--out DIR]

Distances are haversine metres and are not rounded before the 500 m rule.
Old Bus/Subway tables are not read. Other cities' metro stations are ignored.
"""
from __future__ import annotations

import argparse
import csv
import json
import math
import sqlite3
from collections import defaultdict
from difflib import SequenceMatcher
from pathlib import Path

try:
    from poi_extract import DEFAULT_DB, coord_key, display_name, normalize_name, open_poi
except ImportError:
    from tools.poi_extract import DEFAULT_DB, coord_key, display_name, normalize_name, open_poi

REPO = Path(__file__).resolve().parents[1]
METRO_DB = REPO / "android/app/src/main/assets/database/metro.db"
GUIDE = REPO / "android/app/src/main/assets/guide/attractions.json"
SOURCE_MAP = REPO / "data/seed/brt/source_map.csv"
BRT_ROUTES = REPO / "data/seed/brt/routes.csv"
BRT_STOPS = REPO / "data/seed/brt/route_stops.csv"
DEFAULT_OUT = REPO / "work/poi-brt-final-qa/02-assignment"

NEAR_M = 500.0
SHOW_BRT = (
    (250.0, "بسیار نزدیک"),
    (500.0, "نزدیک"),
    (800.0, "نیازمند بررسی برای نمایش"),
    (1000.0, "فقط کاندیدای بررسی"),
)

CATEGORY_MAP = {
    "بیمارستان": "hospital",
    "مراکز درمانی": "hospital",
    "بهداشتی": "hospital",
    "مراکز آموزش عالی": "school",
    "مراکز آموزشی": "school",
    "پارک": "park",
    "سینما": "theater",
    "تئاتر": "theater",
    "فرهنگسرا": "culture",
    "مراکز فرهنگی": "culture",
    "مراکز خرید": "mall",
    "مراکز تجاری": "bazaar",
    "مجتمع تجاري اداري": "office",
    "مجتمع تجاری اداری": "office",
    "ادارات": "office",
    "ادارات شهرداری": "office",
    "وزارت خانه": "office",
    "سازمان ها": "office",
    "سازمان": "office",
    "شرکت ها": "office",
    "مراکز حقوقی": "court",
    "مراکز انتظامی": "public",
    "مراکز نظامی": "public",
    "حمل و نقل": "public",
    "پارکینگ": "public",
    "میادین": "public",
    "مراکز مذهبی": "religious",
    "مساجد": "religious",
    "مراکز زیارتی": "religious",
    "مراکز ورزشی": "sport",
    "هتل": "hotel",
    "موزه": "museum",
    "سفارت": "embassy",
    "مراکز تفریحی": "fun",
    "مکان مهم": "other",
}


def haversine_m(lat1, lon1, lat2, lon2) -> float:
    """Great-circle metres. Same formula as tools/metro_tools/brt/transfers.py."""
    x, y, u, v = map(math.radians, (lat1, lon1, lat2, lon2))
    return 12742017.6 * math.asin(math.sqrt(
        math.sin((x - u) / 2) ** 2 + math.cos(x) * math.cos(u) * math.sin((y - v) / 2) ** 2
    ))


def brt_band(distance: float | None) -> str:
    if distance is None:
        return "بدون فاصله"
    if distance < 250:
        return "بسیار نزدیک"
    if distance < 500:
        return "نزدیک"
    if distance < 800:
        return "نیازمند بررسی برای نمایش"
    if distance < 1000:
        return "فقط کاندیدای بررسی"
    return "دور از ایستگاه"


def open_metro() -> sqlite3.Connection:
    uri = "file:" + METRO_DB.resolve().as_posix() + "?mode=ro&immutable=1"
    conn = sqlite3.connect(uri, uri=True)
    conn.row_factory = sqlite3.Row
    return conn


def load_network():
    raw_logical = {}
    with SOURCE_MAP.open(encoding="utf-8-sig", newline="") as fh:
        for row in csv.DictReader(fh):
            raw_logical[int(row["station_id"])] = int(row["logical_id"])

    def root(station_id: int) -> int:
        seen = set()
        current = station_id
        while current in raw_logical and raw_logical[current] != current and current not in seen:
            seen.add(current)
            current = raw_logical[current]
        return current

    logical = {sid: root(sid) for sid in raw_logical}
    routes = {}
    with BRT_ROUTES.open(encoding="utf-8-sig", newline="") as fh:
        for row in csv.DictReader(fh):
            routes[row["id"]] = row
    platform_meta = defaultdict(lambda: {"lines": set(), "directions": set(), "routes": []})
    with BRT_STOPS.open(encoding="utf-8-sig", newline="") as fh:
        for row in csv.DictReader(fh):
            sid = int(row["station_id"])
            rid = row["route_id"]
            route = routes[rid]
            platform_meta[sid]["lines"].add(route["line_id"])
            platform_meta[sid]["directions"].add(rid.split(":")[-1])
            platform_meta[sid]["routes"].append(rid)

    conn = open_metro()
    try:
        brt_ids = {r[0] for r in conn.execute(
            """SELECT DISTINCT t.station_id FROM route_stop t
               JOIN route r ON r.id = t.route_id
               JOIN line l ON l.id = r.line_id
               WHERE l.network = 'تندروی تهران' AND t.service = 1"""
        )}
        metro_ids = {r[0] for r in conn.execute(
            """SELECT DISTINCT t.station_id FROM route_stop t
               JOIN route r ON r.id = t.route_id
               JOIN line l ON l.id = r.line_id
               WHERE l.network = 'متروی تهران' AND t.service = 1"""
        )}
        stations = {}
        for rec in conn.execute("SELECT id, name_fa, name_en, lat, lon, active FROM station"):
            stations[rec["id"]] = dict(rec)
        metro_lines = defaultdict(list)
        for sid, ref in conn.execute(
            """SELECT t.station_id, l.ref FROM route_stop t
               JOIN route r ON r.id = t.route_id JOIN line l ON l.id = r.line_id
               WHERE l.network = 'متروی تهران' AND t.service = 1"""
        ):
            if ref not in metro_lines[sid]:
                metro_lines[sid].append(ref)
        brt_line_refs = {}
        for lid, ref in conn.execute("SELECT id, ref FROM line WHERE network = 'تندروی تهران'"):
            brt_line_refs[lid] = ref
    finally:
        conn.close()

    def located(ids):
        out = []
        for sid in sorted(ids):
            st = stations.get(sid)
            if not st or st["lat"] is None or st["lon"] is None:
                continue
            if st["active"] == 0:
                continue
            out.append(st)
        return out

    return {
        "stations": stations,
        "brt": located(brt_ids),
        "metro": located(metro_ids),
        "logical": logical,
        "platform_meta": platform_meta,
        "metro_lines": metro_lines,
        "brt_line_refs": brt_line_refs,
        "brt_ids": brt_ids,
        "metro_ids": metro_ids,
        "routes": routes,
    }


def nearest(lat, lon, stations):
    best = None
    best_d = None
    for st in stations:
        d = haversine_m(lat, lon, st["lat"], st["lon"])
        if best_d is None or d < best_d or (d == best_d and st["id"] < best["id"]):
            best, best_d = st, d
    return best, best_d


def similar(a: str, b: str) -> bool:
    if not a or not b:
        return False
    if a == b:
        return True
    shorter, longer = (a, b) if len(a) <= len(b) else (b, a)
    if len(shorter) >= 6 and shorter in longer:
        return True
    return SequenceMatcher(None, a, b).ratio() >= 0.85


def load_guide():
    data = json.loads(GUIDE.read_text(encoding="utf-8"))
    places = [p for p in data["places"] if str(p.get("src", "")) != "z"]
    by_station = defaultdict(list)
    by_name = defaultdict(list)
    for place in places:
        key = normalize_name(place["n"])
        by_station[place["s"]].append(place)
        by_name[key].append(place)
    return data, places, by_station, by_name


def maps_link(lat, lon) -> str:
    return f"https://www.google.com/maps/search/?api=1&query={lat},{lon}"


def assign(out: Path) -> dict:
    net = load_network()
    _, old_places, by_station, by_name = load_guide()
    conn = open_poi(DEFAULT_DB)
    try:
        pois = [dict(r) for r in conn.execute(
            "SELECT id, name, category, type, latitude, longitude FROM Poi ORDER BY id")]
    finally:
        conn.close()

    # Same normalised name and essentially the same point: keep the lowest id.
    seen_dup = {}
    rows = []
    counts = defaultdict(int)

    for poi in pois:
        lat, lon = float(poi["latitude"]), float(poi["longitude"])
        name_disp = display_name(poi["name"])
        name_norm = normalize_name(poi["name"])
        brt, brt_d = nearest(lat, lon, net["brt"])
        metro, metro_d = nearest(lat, lon, net["metro"])
        logical_id = net["logical"].get(brt["id"], brt["id"]) if brt else None
        logical_st = net["stations"].get(logical_id) if logical_id else None
        sibling_ds = []
        if logical_id is not None:
            for st in net["brt"]:
                if net["logical"].get(st["id"], st["id"]) == logical_id:
                    sibling_ds.append((st["id"], haversine_m(lat, lon, st["lat"], st["lon"])))
        closer_platform = min(sibling_ds, key=lambda x: (x[1], x[0]))[0] if sibling_ds else None
        meta = net["platform_meta"].get(closer_platform or (brt["id"] if brt else -1), {})
        line_ids = sorted(meta.get("lines", []))
        line_refs = [net["brt_line_refs"].get(lid, lid) for lid in line_ids]
        directions = sorted(meta.get("directions", []))
        terminals = []
        for rid in meta.get("routes", []):
            terminals.append(net["routes"][rid]["name_fa"])

        closest = "BRT" if brt_d is not None and (metro_d is None or brt_d < metro_d) else "مترو"
        if brt_d is not None and metro_d is not None and abs(brt_d - metro_d) < 1e-6:
            closest = "برابر"
        counts["closest_" + closest] += 1
        if brt_d is not None and brt_d < NEAR_M:
            counts["brt_lt_500"] += 1
        if metro_d is not None and metro_d < NEAR_M:
            counts["metro_lt_500"] += 1
        if brt_d is not None and metro_d is not None and brt_d < NEAR_M and metro_d < NEAR_M:
            counts["both_lt_500"] += 1
        if (brt_d is None or brt_d >= NEAR_M) and (metro_d is None or metro_d >= NEAR_M):
            counts["neither_lt_500"] += 1

        dup_key = (name_norm, round(lat, 5), round(lon, 5))
        true_dup = dup_key in seen_dup
        if not true_dup:
            seen_dup[dup_key] = poi["id"]

        metro_dup = None
        metro_other = None
        if metro:
            for place in by_station.get(metro["id"], []):
                if similar(name_norm, normalize_name(place["n"])):
                    metro_dup = place
                    break
        for place in by_name.get(name_norm, []):
            if metro and place["s"] != metro["id"]:
                metro_other = place
                break
            if similar(name_norm, normalize_name(place["n"])) and metro and place["s"] != metro["id"]:
                metro_other = place
                break
        if metro_dup is None:
            for place in old_places:
                if metro and place["s"] == metro["id"] and similar(name_norm, normalize_name(place["n"])):
                    metro_dup = place
                    break

        cat_key = CATEGORY_MAP.get((poi["category"] or "").strip(), "other")
        shared = False
        # filled later
        add_metro = False
        add_brt = False
        reason = []
        if true_dup:
            reason.append("تکرار همان نام و همان نقطه")
        if metro_d is not None and metro_d < NEAR_M:
            if metro_dup:
                reason.append("از قبل در راهنمای همین ایستگاه مترو هست")
            elif true_dup:
                pass
            else:
                add_metro = True
        elif metro_d is not None and metro_d >= NEAR_M:
            reason.append("فاصله مترو کمتر از ۵۰۰ متر نیست")
        if brt_d is not None and brt_d < NEAR_M:
            if true_dup:
                pass
            else:
                add_brt = True
        elif brt_d is not None and brt_d >= NEAR_M:
            reason.append("فاصله BRT کمتر از ۵۰۰ متر نیست")

        if add_metro:
            counts["add_metro"] += 1
        if add_brt:
            counts["add_brt"] += 1
        if add_metro and add_brt:
            counts["add_both"] += 1
        if metro_dup:
            counts["metro_already"] += 1
        if metro_other:
            counts["metro_other_station"] += 1

        rows.append({
            "id": poi["id"],
            "name": poi["name"],
            "name_display": name_disp,
            "name_normalized": name_norm,
            "category": poi["category"],
            "category_key": cat_key,
            "type": poi["type"],
            "latitude": lat,
            "longitude": lon,
            "brt_platform_id": brt["id"] if brt else "",
            "brt_platform_name": brt["name_fa"] if brt else "",
            "brt_logical_id": logical_id or "",
            "brt_logical_name": (logical_st or brt or {}).get("name_fa", "") if brt else "",
            "brt_line": "،".join(line_refs),
            "brt_line_id": "،".join(line_ids),
            "brt_direction": "،".join(directions),
            "brt_terminal": " | ".join(terminals),
            "brt_closer_platform": closer_platform or "",
            "brt_distance_m": "" if brt_d is None else f"{brt_d:.4f}",
            "brt_band": brt_band(brt_d),
            "brt_sibling_distances": "|".join(f"{sid}:{d:.2f}" for sid, d in sorted(sibling_ds)),
            "metro_id": metro["id"] if metro else "",
            "metro_name": metro["name_fa"] if metro else "",
            "metro_line": "،".join(net["metro_lines"].get(metro["id"], [])) if metro else "",
            "metro_distance_m": "" if metro_d is None else f"{metro_d:.4f}",
            "closest": closest,
            "true_duplicate_of": seen_dup[dup_key] if true_dup else "",
            "metro_existing_name": metro_dup["n"] if metro_dup else "",
            "metro_other_station": metro_other["s"] if metro_other else "",
            "add_metro": int(add_metro),
            "add_brt": int(add_brt),
            "reason": "؛ ".join(reason),
            "poi_link": maps_link(lat, lon),
            "metro_link": maps_link(metro["lat"], metro["lon"]) if metro else "",
            "brt_link": maps_link(brt["lat"], brt["lon"]) if brt else "",
        })

    # Shared coordinates: mark, do not merge.
    groups = defaultdict(list)
    for row in rows:
        groups[coord_key(row["latitude"], row["longitude"])].append(row)
    for group in groups.values():
        if len(group) > 1:
            for row in group:
                row["shared_coordinate"] = 1
                row["coord_status"] = "Needs Review"
        else:
            row["shared_coordinate"] = 0
            row["coord_status"] = "OK"

    out.mkdir(parents=True, exist_ok=True)
    fields = list(rows[0].keys())
    for extra in ("shared_coordinate", "coord_status"):
        if extra not in fields:
            fields.append(extra)
    with (out / "poi_assignment.csv").open("w", encoding="utf-8-sig", newline="") as fh:
        writer = csv.DictWriter(fh, fieldnames=fields)
        writer.writeheader()
        writer.writerows(rows)

    summary = {
        "poi": len(rows),
        "brt_platforms": len(net["brt"]),
        "brt_logical": len({net["logical"].get(s["id"], s["id"]) for s in net["brt"]}),
        "metro_tehran": len(net["metro"]),
        "old_guide_places": len(old_places),
        **{k: counts[k] for k in sorted(counts)},
        "add_metro": counts["add_metro"],
        "add_brt": counts["add_brt"],
        "add_both": counts["add_both"],
        "brt_stations_with_places": len({
            r["brt_logical_id"] for r in rows if r["add_brt"]
        }),
    }
    (out / "assignment_summary.json").write_text(
        json.dumps(summary, ensure_ascii=False, indent=2), encoding="utf-8")
    write_report(out / "ASSIGN_REPORT.md", summary)
    return summary


def write_report(path: Path, summary: dict) -> None:
    expected = {
        "closest_BRT": 439,
        "closest_مترو": 469,
        "brt_lt_500": 284,
        "metro_lt_500": 290,
        "both_lt_500": 131,
        "neither_lt_500": 465,
    }
    lines = [
        "# انتساب مکان‌ها",
        "",
        f"- مکان: {summary['poi']}",
        f"- سکوی فعال BRT: {summary['brt_platforms']}",
        f"- ایستگاه منطقی BRT: {summary['brt_logical']}",
        f"- ایستگاه متروی تهران: {summary['metro_tehran']}",
        f"- مکان قبلی راهنما: {summary['old_guide_places']}",
        "",
        "## شمارش فاصله روی تمام ردیف‌ها (پیش از حذف تکرار)",
        "",
    ]
    for key, exp in expected.items():
        got = summary.get(key, 0)
        mark = "مطابق بررسی اولیه" if got == exp else f"اختلاف با بررسی اولیه ({exp})"
        lines.append(f"- {key}: {got} — {mark}")
    lines += [
        "",
        f"- پیشنهاد افزودن به مترو: {summary.get('add_metro', 0)}",
        f"- پیشنهاد افزودن به BRT: {summary.get('add_brt', 0)}",
        f"- مشترک هر دو: {summary.get('add_both', 0)}",
        f"- ایستگاه منطقی BRT دارای مکان: {summary.get('brt_stations_with_places', 0)}",
        "",
        "فاصله پیش از شرط ۵۰۰ متر گرد نشده است. شرط پذیرش `distance < 500.0` است.",
        "مکان‌های راهنمای قبلی مترو حذف نشده‌اند.",
    ]
    path.write_text("\n".join(lines) + "\n", encoding="utf-8")


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--out", type=Path, default=DEFAULT_OUT)
    args = parser.parse_args()
    summary = assign(args.out)
    print(json.dumps(summary, ensure_ascii=False))


if __name__ == "__main__":
    main()

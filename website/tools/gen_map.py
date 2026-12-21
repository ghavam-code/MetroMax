"""Build interactive map data for Tehran+Karaj and the other city pages.

Reads only published seed CSVs (station positions, line colours, track courses).
No ride, cell or master-DB data is used.
Run from the project root:  python website/tools/gen_map.py
"""
from __future__ import annotations

import csv
import json
import math
import sys
from collections import defaultdict
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "tools"))
from metro_tools.course import fit  # noqa: E402
from decode_basemap import load as load_basemap  # noqa: E402

SEED = ROOT / "data" / "seed"
OUT = ROOT / "website" / "site" / "assets" / "js"
IMG = ROOT / "website" / "site" / "assets" / "img"
TARGET = 1500

TEHRAN_LINES = [
    "tehran-1", "tehran-1p", "tehran-2", "tehran-3", "tehran-4", "tehran-4m",
    "tehran-5", "tehran-5g", "tehran-6", "tehran-7",
]
TEHRAN_NAMES = {
    "تجریش": "t", "امام خمینی": "t", "میدان آزادی": "t", "ارم سبز": "t", "صادقیه": "t",
    "فرهنگسرا": "t", "بسیج": "t", "علامه جعفری": "t", "شهید نواب صفوی": "b",
    "دکتر شریعتی": "t", "میدان محمدیه": "b", "دروازه دولت": "t", "ورزشگاه آزادی": "t",
    "کهریزک": "b", "راه آهن": "b", "شهید قدوسی": "t", "کرج (شهید سلطانی)": "t",
    "گلشهر": "t", "شهید قاسم سلیمانی": "t", "شهر پرند": "b", "فرودگاه امام خمینی": "b",
    "چهل و پنج متری گلشهر": "t",
}
LINE_LABELS = {
    "tehran-1": ("1", "خط ۱", "Line 1"),
    "tehran-1p": ("1P", "خط ۱ فرعی", "Line 1 branch"),
    "tehran-2": ("2", "خط ۲", "Line 2"),
    "tehran-3": ("3", "خط ۳", "Line 3"),
    "tehran-4": ("4", "خط ۴", "Line 4"),
    "tehran-4m": ("4M", "خط ۴ فرعی", "Line 4 branch"),
    "tehran-5": ("5", "خط ۵", "Line 5"),
    "tehran-5g": ("5G", "خط ۵G", "Line 5G"),
    "tehran-6": ("6", "خط ۶", "Line 6"),
    "tehran-7": ("7", "خط ۷", "Line 7"),
    "karaj-2": ("K2", "خط ۲ کرج", "Karaj Line 2"),
}


def read(path):
    with path.open(encoding="utf-8") as handle:
        return list(csv.DictReader(handle))


def load_course(paths):
    course = defaultdict(list)
    for path in paths:
        if not path.is_file():
            continue
        for row in read(path):
            course[(row["line_id"], row["station_a"], row["station_b"])].append(
                (int(row["seq"]), float(row["lat"]), float(row["lon"]))
            )
    return course


def hop(line_id, a, b, stations, course):
    start = (float(stations[a]["lat"]), float(stations[a]["lon"]))
    end = (float(stations[b]["lat"]), float(stations[b]["lon"]))
    key = (line_id, a, b) if (line_id, a, b) in course else (line_id, b, a)
    raw = [(lat, lon) for _, lat, lon in sorted(course[key])] if key in course else []
    middle = fit(start, end, raw) if raw else []
    return [start] + middle + [end]


def project_factory(points):
    lats = [p[0] for p in points]
    lons = [p[1] for p in points]
    lat0, lat1 = min(lats), max(lats)
    lon0, lon1 = min(lons), max(lons)
    pad_lat = max(0.012, (lat1 - lat0) * 0.06)
    pad_lon = max(0.012, (lon1 - lon0) * 0.06)
    lat0 -= pad_lat
    lat1 += pad_lat
    lon0 -= pad_lon
    lon1 += pad_lon
    mid = (lat0 + lat1) / 2
    span_x = (lon1 - lon0) * math.cos(math.radians(mid))
    span_y = lat1 - lat0
    scale = TARGET / max(span_x, span_y, 0.01)

    def px(lat, lon):
        return (lon - lon0) * math.cos(math.radians(mid)) * scale, (lat1 - lat) * scale

    width, height = px(lat0, lon1)
    return px, round(width), round(height)


def simplify(points, tolerance):
    if len(points) < 3:
        return points
    ax, ay = points[0]
    bx, by = points[-1]
    dx, dy = bx - ax, by - ay
    span = dx * dx + dy * dy
    worst, at = 0.0, 0
    for i in range(1, len(points) - 1):
        px, py = points[i]
        if span == 0:
            dist = math.hypot(px - ax, py - ay)
        else:
            t = max(0.0, min(1.0, ((px - ax) * dx + (py - ay) * dy) / span))
            dist = math.hypot(px - (ax + t * dx), py - (ay + t * dy))
        if dist > worst:
            worst, at = dist, i
    if worst <= tolerance:
        return [points[0], points[-1]]
    return simplify(points[:at + 1], tolerance)[:-1] + simplify(points[at:], tolerance)


def add_basemap(result, px, slug, width, height):
    layers, places = load_basemap(slug)
    roads = []
    for kind, polys in enumerate(layers[:3]):
        parts = []
        for poly in polys:
            xy = [px(lat, lon) for lat, lon in poly]
            if not any(-40 <= x <= width + 40 and -40 <= y <= height + 40 for x, y in xy):
                continue
            xy = simplify(xy, 1.4 if kind == 0 else 2.0)
            if len(xy) >= 2:
                parts.append("M" + " L".join(f"{x:.0f} {y:.0f}" for x, y in xy))
        if parts:
            roads.append({"k": kind, "d": " ".join(parts)})
    named = []
    for kind, lat, lon, name in places:
        if kind < 2:
            continue
        x, y = px(lat, lon)
        if 0 <= x <= width and 0 <= y <= height:
            named.append({"x": round(x), "y": round(y), "n": name, "k": kind})
    result["roads"] = roads
    result["places"] = named


def build_schematic(lines, stations):
    pos = {
        row["station_id"]: (float(row["map_x"]), float(row["map_y"]))
        for row in read(SEED / "schematic.csv")
    }
    bends = defaultdict(list)
    for row in read(SEED / "schematic_bends.csv"):
        bends[(row["line_id"], row["station_a"], row["station_b"])].append(
            (int(row["seq"]), float(row["x"]), float(row["y"]))
        )
    raw = []
    drawn = []
    on_line = defaultdict(set)
    for line in lines:
        hops = []
        seq = [sid for sid in line["seq"] if sid in pos]
        for a, b in zip(seq, seq[1:]):
            extra = bends.get((line["id"], a, b)) or list(reversed(bends.get((line["id"], b, a), [])))
            # Keep this schematic hop straight in both Tehran map exports.
            if line["id"] == "tehran-7" and {stations[a]["name_fa"], stations[b]["name_fa"]} == {"توحید", "مدافعان سلامت"}:
                extra = []
            pts = [pos[a]] + [(x, y) for _, x, y in sorted(extra)] + [pos[b]]
            hops.append(pts)
            raw.extend(pts)
            on_line[a].add(line["id"])
            on_line[b].add(line["id"])
        if hops:
            drawn.append((line, hops))
    if not raw:
        return None
    xs = [p[0] for p in raw]
    ys = [p[1] for p in raw]
    pad = 1.2
    min_x, max_x = min(xs) - pad, max(xs) + pad
    min_y, max_y = min(ys) - pad, max(ys) + pad
    scale = TARGET / max(max_x - min_x, max_y - min_y, 1)

    def px(x, y):
        return (x - min_x) * scale, (y - min_y) * scale

    width = round((max_x - min_x) * scale)
    height = round((max_y - min_y) * scale)
    out_lines = []
    for line, hops in drawn:
        parts = []
        for pts in hops:
            xy = [px(x, y) for x, y in pts]
            parts.append("M" + " L".join(f"{x:.1f} {y:.1f}" for x, y in xy))
        ref, name_fa, name_en = line["label"]
        out_lines.append({
            "id": line["id"], "ref": ref, "nameFa": name_fa, "nameEn": name_en,
            "color": line["color"], "d": " ".join(parts),
        })
    dots, named = [], []
    for sid, line_ids in on_line.items():
        x, y = px(*pos[sid])
        line_list = sorted(line_ids)
        dots.append([round(x, 1), round(y, 1), 1 if len(line_ids) > 1 else 0, line_list])
        named.append({
            "x": round(x, 1), "y": round(y, 1), "n": stations[sid]["name_fa"],
            "p": "t", "lines": line_list,
        })
    return {
        "w": width, "h": height, "lines": out_lines, "dots": dots,
        "names": named, "stationsShown": len(on_line),
    }


def build(lines, stations, course, names, label_all=False, focus_ids=None, city=None, schematic=False):
    raw_points = []
    drawn = []
    on_line = defaultdict(set)
    for line in lines:
        hops = []
        for a, b in zip(line["seq"], line["seq"][1:]):
            if a not in stations or b not in stations:
                continue
            if not stations[a]["lat"] or not stations[b]["lat"]:
                continue
            pts = hop(line["id"], a, b, stations, course)
            hops.append(pts)
            raw_points.extend(pts)
            on_line[a].add(line["id"])
            on_line[b].add(line["id"])
        drawn.append((line, hops))
    px, width, height = project_factory(raw_points)
    out_lines = []
    for line, hops in drawn:
        parts = []
        for pts in hops:
            xy = [px(lat, lon) for lat, lon in pts]
            parts.append("M" + " L".join(f"{x:.1f} {y:.1f}" for x, y in xy))
        ref, name_fa, name_en = line["label"]
        out_lines.append({
            "id": line["id"], "ref": ref, "nameFa": name_fa, "nameEn": name_en,
            "color": line["color"], "d": " ".join(parts),
        })
    dots, named = [], []
    for sid, line_ids in on_line.items():
        x, y = px(float(stations[sid]["lat"]), float(stations[sid]["lon"]))
        name = stations[sid]["name_fa"]
        line_list = sorted(line_ids)
        dots.append([round(x, 1), round(y, 1), 1 if len(line_ids) > 1 else 0, line_list])
        if label_all or name in names or len(on_line) <= 28:
            named.append({
                "x": round(x, 1), "y": round(y, 1), "n": name,
                "p": names.get(name, "t"), "lines": line_list,
            })
    result = {
        "w": width, "h": height, "lines": out_lines, "dots": dots,
        "names": named, "stationsShown": len(on_line),
    }
    if city:
        add_basemap(result, px, city, width, height)
    if schematic:
        drawn_schematic = build_schematic(lines, stations)
        if drawn_schematic:
            result["schematic"] = drawn_schematic
    if focus_ids:
        xs, ys = [], []
        for sid in focus_ids:
            if sid not in stations or not stations[sid].get("lat"):
                continue
            x, y = px(float(stations[sid]["lat"]), float(stations[sid]["lon"]))
            xs.append(x)
            ys.append(y)
        if xs:
            pad = 80
            result["focus"] = {
                "x": round(max(0, min(xs) - pad), 1),
                "y": round(max(0, min(ys) - pad), 1),
                "w": round(min(width, max(xs) + pad) - max(0, min(xs) - pad), 1),
                "h": round(min(height, max(ys) + pad) - max(0, min(ys) - pad), 1),
            }
    return result


def write_js(path, data, comment):
    path.write_text(
        "/* " + comment + " */\nwindow.METRO_MAP = " + json.dumps(data, ensure_ascii=False, separators=(",", ":")) + ";\n",
        encoding="utf-8",
    )


def write_svg(path, data, title):
    parts = [
        f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {data["w"]} {data["h"]}">',
        f"<title>{title}</title>",
        '<rect width="100%" height="100%" fill="#102943"/>',
    ]
    for line in data["lines"]:
        parts.append(
            f'<path fill="none" stroke="{line["color"]}" stroke-width="8" stroke-linecap="round" stroke-linejoin="round" d="{line["d"]}"/>'
        )
    for dot in data["dots"]:
        x, y, hub = dot[0], dot[1], dot[2]
        parts.append(f'<circle cx="{x}" cy="{y}" r="{8 if hub else 5}" fill="#102943" stroke="#E9E9E4" stroke-width="3"/>')
    for name in data.get("names", []):
        parts.append(
            f'<text x="{name["x"] - 12:.1f}" y="{name["y"] - 12:.1f}" fill="#E9E9E4" font-size="16" font-family="Tahoma, sans-serif">{name["n"]}</text>'
        )
    parts.append("</svg>")
    path.write_text("\n".join(parts) + "\n", encoding="utf-8")


def tehran_network():
    stations = {row["id"]: row for row in read(SEED / "stations.csv")}
    stations.update({row["id"]: row for row in read(SEED / "karaj" / "stations.csv")})
    status = {row["id"]: row for row in read(SEED / "station_status.csv")}
    routes = {row["id"]: row for row in read(SEED / "routes.csv")}
    stops = defaultdict(list)
    for row in read(SEED / "route_stops.csv"):
        stops[row["route_id"]].append((int(row["seq"]), row["station_id"]))
    colors = {row["id"]: row["color"] for row in read(SEED / "lines.csv")}
    colors["karaj-2"] = "#8E24AA"
    lines = []
    for line_id in TEHRAN_LINES:
        best = max((row for row in routes.values() if row["line_id"] == line_id), key=lambda row: len(stops[row["id"]]))
        seq = [
            sid for _, sid in sorted(stops[best["id"]])
            if stations.get(sid, {}).get("lat") and status.get(sid, {"active": "1"})["active"] == "1"
        ]
        lines.append({"id": line_id, "color": colors[line_id], "seq": seq, "label": LINE_LABELS[line_id]})
    karaj_stops = sorted(read(SEED / "karaj" / "route_stops.csv"), key=lambda row: int(row["seq"]))
    lines.append({
        "id": "karaj-2", "color": "#8E24AA",
        "seq": [row["station_id"] for row in karaj_stops if row["service"] == "1"],
        "label": LINE_LABELS["karaj-2"],
    })
    course = load_course([SEED / "geo_tracks.csv", SEED / "geo_tracks_osm.csv"])
    return lines, stations, course


def city_network(slug):
    folder = SEED / "cities" / slug
    stations = {row["id"]: row for row in read(folder / "stations.csv")}
    routes = defaultdict(list)
    for row in read(folder / "route_stops.csv"):
        routes[row["route_id"]].append(row)
    lines = []
    for line in read(folder / "lines.csv"):
        options = [stops for route_id, stops in routes.items() if route_id.startswith(line["id"] + ":")]
        stops = sorted(max(options, key=len), key=lambda row: int(row["seq"]))
        lines.append({
            "id": line["id"], "color": line["color"],
            "seq": [row["station_id"] for row in stops if row["service"] == "1"],
            "label": (line["ref"], line["name_fa"], line["name_en"]),
        })
    return lines, stations, load_course([folder / "geo_tracks.csv"])


def karaj_network():
    stations = {row["id"]: row for row in read(SEED / "stations.csv")}
    stations.update({row["id"]: row for row in read(SEED / "karaj" / "stations.csv")})
    karaj_stops = sorted(read(SEED / "karaj" / "route_stops.csv"), key=lambda row: int(row["seq"]))
    lines = [
        {"id": "karaj-2", "color": "#8E24AA", "seq": [row["station_id"] for row in karaj_stops if row["service"] == "1"], "label": LINE_LABELS["karaj-2"]},
        {"id": "tehran-5", "color": "#008033", "seq": ["3", "4", "5", "6", "7"], "label": LINE_LABELS["tehran-5"]},
        {"id": "tehran-5g", "color": "#A93A33", "seq": ["1", "2", "3"], "label": LINE_LABELS["tehran-5g"]},
    ]
    course = load_course([SEED / "geo_tracks.csv", SEED / "geo_tracks_osm.csv"])
    return lines, stations, course


def tehran_city_network():
    lines, stations, course = tehran_network()
    kept = []
    for line in lines:
        if line["id"] in {"tehran-1p", "tehran-5g", "karaj-2"}:
            continue
        if line["id"] == "tehran-5":
            line = dict(line)
            line["seq"] = [sid for sid in line["seq"] if sid in {"11", "12", "13"}]
        kept.append(line)
    return kept, stations, course


def tehran_focus_ids(lines):
    ids = set()
    for line in lines:
        if line["id"] in {"tehran-1p", "tehran-5g", "karaj-2"}:
            continue
        if line["id"] == "tehran-5":
            ids.update(sid for sid in line["seq"] if sid in {"11", "12", "13"})
        else:
            ids.update(line["seq"])
    return ids


def main():
    lines, stations, course = tehran_network()
    tehran = build(lines, stations, course, TEHRAN_NAMES, label_all=True, focus_ids=tehran_focus_ids(lines), city="tehran", schematic=True)
    write_js(OUT / "mapdata.js", tehran, "generated by website/tools/gen_map.py; do not edit")
    city_lines, city_stations, city_course = tehran_city_network()
    tehran_city = build(city_lines, city_stations, city_course, TEHRAN_NAMES, label_all=True, city="tehran", schematic=True)
    write_js(OUT / "map-tehran.js", tehran_city, "generated by website/tools/gen_map.py; do not edit")
    write_svg(IMG / "map-tehran.svg", tehran_city, "نقشه جغرافیایی مترو تهران")
    print("tehran-city", tehran_city["w"], tehran_city["h"], "stations", tehran_city["stationsShown"], "lines", len(tehran_city["lines"]))
    write_svg(IMG / "network.svg", tehran, "نقشه تهران و کرج")
    write_svg(IMG / "network-en.svg", tehran, "Tehran and Karaj metro map")
    print("tehran", tehran["w"], tehran["h"], "stations", tehran["stationsShown"], "lines", len(tehran["lines"]))

    cities = {
        "mashhad": city_network("mashhad"),
        "isfahan": city_network("isfahan"),
        "shiraz": city_network("shiraz"),
        "tabriz": city_network("tabriz"),
        "karaj": karaj_network(),
    }
    for slug, (city_lines, city_stations, city_course) in cities.items():
        data = build(city_lines, city_stations, city_course, {}, label_all=True, city="tehran" if slug == "karaj" else slug)
        write_js(OUT / f"map-{slug}.js", data, "generated by website/tools/gen_map.py; do not edit")
        print(slug, data["w"], data["h"], "stations", data["stationsShown"])


if __name__ == "__main__":
    main()

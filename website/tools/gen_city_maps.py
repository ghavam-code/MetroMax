"""Draw geographic city maps from the project's seed positions and rail courses.

Reads only published seed CSVs (station coordinates, line colours, track courses).
No ride, cell or master-DB data is used.
Run from the project root:  python website/tools/gen_city_maps.py
"""
from __future__ import annotations

import csv
import math
import sys
from collections import defaultdict
from pathlib import Path
from xml.sax.saxutils import escape

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "tools"))
from metro_tools.course import fit  # noqa: E402

SEED = ROOT / "data" / "seed"
OUT = ROOT / "website" / "site" / "assets" / "img"
PAD = 78
SCALE = 6200


def read(path):
    with path.open(encoding="utf-8") as handle:
        return list(csv.DictReader(handle))


def load_course(path):
    course = defaultdict(list)
    if not path.is_file():
        return course
    for row in read(path):
        course[(row["line_id"], row["station_a"], row["station_b"])].append(
            (int(row["seq"]), float(row["lat"]), float(row["lon"]))
        )
    return course


def project(lat, lon, lat0):
    return lon * math.cos(math.radians(lat0)) * SCALE, -lat * SCALE


def hop_points(line_id, a, b, stations, course):
    start = (float(stations[a]["lat"]), float(stations[a]["lon"]))
    end = (float(stations[b]["lat"]), float(stations[b]["lon"]))
    key = (line_id, a, b) if (line_id, a, b) in course else (line_id, b, a)
    raw = [(lat, lon) for _, lat, lon in sorted(course[key])] if key in course else []
    middle = fit(start, end, raw) if raw else []
    return [start] + middle + [end]


def city_network(slug):
    folder = SEED / "cities" / slug
    stations = {row["id"]: row for row in read(folder / "stations.csv")}
    lines = read(folder / "lines.csv")
    routes = defaultdict(list)
    for row in read(folder / "route_stops.csv"):
        routes[row["route_id"]].append(row)
    drawn = []
    for line in lines:
        options = [stops for route_id, stops in routes.items() if route_id.startswith(line["id"] + ":")]
        stops = max(options, key=len)
        stops = sorted(stops, key=lambda row: int(row["seq"]))
        drawn.append({
            "id": line["id"],
            "name": line["name_fa"],
            "color": line["color"],
            "path": [row["station_id"] for row in stops],
            "open": [row["station_id"] for row in stops if row["service"] == "1"],
        })
    return stations, drawn, load_course(folder / "geo_tracks.csv")


def karaj_network():
    stations = {row["id"]: row for row in read(SEED / "stations.csv")}
    stations.update({row["id"]: row for row in read(SEED / "karaj" / "stations.csv")})
    karaj_stops = sorted(read(SEED / "karaj" / "route_stops.csv"), key=lambda row: int(row["seq"]))
    line5 = ["3", "4", "5", "6", "7"]
    line5g = ["1", "2", "3"]
    drawn = [
        {
            "id": "karaj-2",
            "name": "خط ۲ کرج",
            "color": "#8E24AA",
            "path": [row["station_id"] for row in karaj_stops],
            "open": [row["station_id"] for row in karaj_stops if row["service"] == "1"],
        },
        {"id": "tehran-5", "name": "خط ۵", "color": "#008033", "path": line5, "open": line5},
        {"id": "tehran-5g", "name": "خط ۵G", "color": "#A93A33", "path": line5g, "open": line5g},
    ]
    course = load_course(SEED / "geo_tracks.csv")
    course.update(load_course(SEED / "geo_tracks_osm.csv"))
    return stations, drawn, course


def boxes_overlap(a, b):
    return not (a[2] < b[0] or b[2] < a[0] or a[3] < b[1] or b[3] < a[1])


def draw(slug, title, stations, lines, course):
    lat0 = sum(float(stations[sid]["lat"]) for line in lines for sid in line["open"]) / sum(len(line["open"]) for line in lines)
    raw = []
    for line in lines:
        for a, b in zip(line["path"], line["path"][1:]):
            raw.append((line, hop_points(line["id"], a, b, stations, course)))
    xs, ys = [], []
    projected = []
    for line, points in raw:
        xy = [project(lat, lon, lat0) for lat, lon in points]
        projected.append((line, xy))
        xs.extend(x for x, _ in xy)
        ys.extend(y for _, y in xy)
    min_x, max_x = min(xs), max(xs)
    min_y, max_y = min(ys), max(ys)
    fit = 1400 / max(max_x - min_x, max_y - min_y, 1)
    width = (max_x - min_x) * fit + PAD * 2
    height = (max_y - min_y) * fit + PAD * 2 + 36

    def shift(x, y):
        return (x - min_x) * fit + PAD, (y - min_y) * fit + PAD + 28

    parts = [
        f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {width:.0f} {height:.0f}" role="img" aria-label="{escape(title)}">',
        f"<title>{escape(title)}</title>",
        '<rect width="100%" height="100%" fill="#f4f8fb"/>',
    ]
    legend_x = 16
    for line in lines:
        parts.append(
            f'<rect x="{legend_x}" y="12" width="18" height="8" rx="4" fill="{line["color"]}"/>'
            f'<text x="{legend_x + 24}" y="22" fill="#102641" font-size="16" font-family="Tahoma, sans-serif">{escape(line["name"])}</text>'
        )
        legend_x += 28 + len(line["name"]) * 9

    for line, xy in projected:
        d = "M" + " L".join(f"{shift(x, y)[0]:.1f} {shift(x, y)[1]:.1f}" for x, y in xy)
        parts.append(
            f'<path d="{d}" fill="none" stroke="{line["color"]}" stroke-width="7" stroke-linecap="round" stroke-linejoin="round"/>'
        )

    on_line = defaultdict(set)
    for line in lines:
        for sid in line["open"]:
            on_line[sid].add(line["id"])

    placed = []
    labels = []
    order = sorted(on_line, key=lambda sid: (0 if len(on_line[sid]) > 1 else 1, sid))
    for sid in order:
        lat, lon = float(stations[sid]["lat"]), float(stations[sid]["lon"])
        x, y = shift(*project(lat, lon, lat0))
        hub = len(on_line[sid]) > 1
        color = next(line["color"] for line in lines if sid in line["open"])
        radius = 8 if hub else 5.5
        name = stations[sid]["name_fa"]
        parts.append(
            f'<circle cx="{x:.1f}" cy="{y:.1f}" r="{radius}" fill="#fff" stroke="{color}" stroke-width="3">'
            f"<title>{escape(name)}</title></circle>"
        )
        candidates = [(14, -12, "start"), (14, 20, "start"), (-14, -12, "end"), (-14, 20, "end"), (0, -18, "middle"), (0, 26, "middle")]
        chosen = None
        for dx, dy, anchor in candidates:
            tw = max(42, len(name) * 9.2)
            left = x + dx - (tw if anchor == "end" else tw / 2 if anchor == "middle" else 0)
            box = (left, y + dy - 16, left + tw, y + dy + 6)
            if box[0] < 4 or box[2] > width - 4 or box[1] < 28 or box[3] > height - 4:
                continue
            if any(boxes_overlap(box, other) for other in placed):
                continue
            chosen = (x + dx, y + dy, anchor, box)
            break
        if chosen:
            lx, ly, anchor, box = chosen
            placed.append(box)
            size = 16 if hub or len(on_line) <= 22 else 14
            labels.append(
                f'<text x="{lx:.1f}" y="{ly:.1f}" text-anchor="{anchor}" fill="#102641" font-size="{size}" font-family="Tahoma, sans-serif">{escape(name)}</text>'
            )
    parts.extend(labels)
    parts.append("</svg>")
    path = OUT / f"map-{slug}.svg"
    path.write_text("\n".join(parts) + "\n", encoding="utf-8")
    print(slug, f"{width:.0f}x{height:.0f}", "stations", len(on_line), path.name)


def tehran_city_network():
    stations, lines, course = tehran_network()
    kept = []
    for line in lines:
        if line["id"] in {"tehran-1p", "tehran-5g", "karaj-2"}:
            continue
        if line["id"] == "tehran-5":
            line = dict(line)
            line["path"] = [sid for sid in line["path"] if sid in {"11", "12", "13"}]
            line["open"] = list(line["path"])
        kept.append(line)
    return stations, kept, course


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
    names = {
        "tehran-1": "خط ۱", "tehran-1p": "خط ۱ فرعی", "tehran-2": "خط ۲", "tehran-3": "خط ۳",
        "tehran-4": "خط ۴", "tehran-4m": "خط ۴ فرعی", "tehran-5": "خط ۵", "tehran-5g": "خط ۵G",
        "tehran-6": "خط ۶", "tehran-7": "خط ۷", "karaj-2": "خط ۲ کرج",
    }
    drawn = []
    for line_id in (
        "tehran-1", "tehran-1p", "tehran-2", "tehran-3", "tehran-4", "tehran-4m",
        "tehran-5", "tehran-5g", "tehran-6", "tehran-7",
    ):
        best = max((row for row in routes.values() if row["line_id"] == line_id), key=lambda row: len(stops[row["id"]]))
        seq = [
            sid for _, sid in sorted(stops[best["id"]])
            if stations.get(sid, {}).get("lat") and status.get(sid, {"active": "1"})["active"] == "1"
        ]
        drawn.append({"id": line_id, "name": names[line_id], "color": colors[line_id], "path": seq, "open": seq})
    karaj_stops = sorted(read(SEED / "karaj" / "route_stops.csv"), key=lambda row: int(row["seq"]))
    karaj_ids = [row["station_id"] for row in karaj_stops if row["service"] == "1"]
    drawn.append({"id": "karaj-2", "name": names["karaj-2"], "color": "#8E24AA", "path": karaj_ids, "open": karaj_ids})
    course = load_course(SEED / "geo_tracks.csv")
    course.update(load_course(SEED / "geo_tracks_osm.csv"))
    return stations, drawn, course


def main():
    titles = {
        "mashhad": "نقشه جغرافیایی مترو مشهد",
        "isfahan": "نقشه جغرافیایی مترو اصفهان",
        "shiraz": "نقشه جغرافیایی مترو شیراز",
        "tabriz": "نقشه جغرافیایی مترو تبریز",
        "karaj": "نقشه جغرافیایی مترو کرج و اتصال خط ۵",
        "tehran-karaj": "نقشه جغرافیایی مترو تهران و کرج",
        "tehran": "نقشه جغرافیایی مترو تهران",
    }
    for slug in ("mashhad", "isfahan", "shiraz", "tabriz"):
        stations, lines, course = city_network(slug)
        draw(slug, titles[slug], stations, lines, course)
    stations, lines, course = karaj_network()
    draw("karaj", titles["karaj"], stations, lines, course)
    stations, lines, course = tehran_network()
    draw("tehran-karaj", titles["tehran-karaj"], stations, lines, course)
    stations, lines, course = tehran_city_network()
    draw("tehran", titles["tehran"], stations, lines, course)


if __name__ == "__main__":
    main()

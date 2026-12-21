"""Write the website routing files from the same seed the city maps use.

Station names and order follow the project's published routes. Tehran keeps its
existing routing file; only Karaj aliases are added there.
Run from the project root:  python website/tools/export_city_networks.py
"""
from __future__ import annotations

import csv
import json
from collections import defaultdict
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SEED = ROOT / "data" / "seed"
OUT = ROOT / "website" / "site" / "assets" / "data"

CITIES = {
    "mashhad": {
        "nameFa": "مشهد",
        "nameEn": "Mashhad",
        "aliases": {
            "فرودگاه شهید هاشمی نژاد": "فرودگاه",
            "میدان آزادی": "آزادی",
            "شهید صیاد شیرازی": "صیاد شیرازی",
            "میدان فلسطین": "فلسطین",
            "شهید فرج الله شوشتری": "طالقانی",
            "شهید مفتح": "مفتح",
            "شهید فکوری": "فکوری",
            "حرم مطهر باب الجواد": "باب الجواد",
            "پایانه امام رضا": "پایانه مسافربری امام رضا",
        },
    },
    "isfahan": {
        "nameFa": "اصفهان",
        "nameEn": "Isfahan",
        "aliases": {
            "گلستان": "مترو گلستان",
            "کاوه": "پایانه کاوه",
            "شهید چمران": "چمران",
            "دکتر شریعتی": "شریعتی",
            "سی‌وسه پل": "سی و سه پل",
        },
    },
    "shiraz": {
        "nameFa": "شیراز",
        "nameEn": "Shiraz",
        "aliases": {
            "میدان ولیعصر": "ولیعصر",
            "ولی عصر": "ولیعصر",
        },
    },
    "tabriz": {
        "nameFa": "تبریز",
        "nameEn": "Tabriz",
        "aliases": {
            "ائل گلی": "ائل گؤلی",
            "ائلگلی": "ائل گؤلی",
            "امام رضا": "گلشهر",
            "قونقا": "گارزان",
            "گازران": "گارزان",
            "امام حسین": "میدان امام حسین",
            "شهید باکری": "شهیدباکری",
        },
    },
}


def read(path):
    with path.open(encoding="utf-8") as handle:
        return list(csv.DictReader(handle))


def network(slug, meta):
    folder = SEED / "cities" / slug
    stations = {row["id"]: row for row in read(folder / "stations.csv")}
    routes = defaultdict(list)
    for row in read(folder / "route_stops.csv"):
        if row["service"] == "1":
            routes[row["route_id"]].append(row)
    lines = []
    for line in read(folder / "lines.csv"):
        options = [stops for route_id, stops in routes.items() if route_id.startswith(line["id"] + ":")]
        stops = sorted(max(options, key=len), key=lambda row: int(row["seq"]))
        lines.append({
            "id": line["ref"],
            "nameFa": line["name_fa"],
            "nameEn": line["name_en"],
            "color": line["color"],
            "hoursFa": "",
            "stations": [stations[row["station_id"]]["name_fa"] for row in stops],
        })
    return {
        "id": slug,
        "networkId": slug,
        "nameFa": meta["nameFa"],
        "nameEn": meta["nameEn"],
        "status": "active",
        "updatedAt": "2026-12-20",
        "transferCost": 3,
        "sources": [{"name": "فهرست ایستگاه‌های ثبت‌شده در مترومکس", "checkedAt": "2026-12-20"}],
        "aliases": meta["aliases"],
        "notesFa": "نام و ترتیب ایستگاه‌ها با شبکهٔ ثبت‌شده در اپ یکی است.",
        "lines": lines,
    }


def main():
    for slug, meta in CITIES.items():
        path = OUT / f"{slug}.json"
        path.write_text(json.dumps(network(slug, meta), ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
        print(path.name, sum(len(line["stations"]) for line in network(slug, meta)["lines"]))
    tehran_path = OUT / "tehran.json"
    tehran = json.loads(tehran_path.read_text(encoding="utf-8"))
    tehran["aliases"].update({
        "چهل و پنج متری گلشهر": "کرج ۴۵ متری گلشهر",
        "رجایی‌شهر": "کرج رجایی شهر",
        "طالقانی کرج": "کرج آیت الله طالقانی",
    })
    tehran_path.write_text(json.dumps(tehran, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print("tehran.json aliases", len(tehran["aliases"]))


if __name__ == "__main__":
    main()

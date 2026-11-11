"""Writes data/seed/karaj/*.csv: the Karaj metro lines that are not open yet (hand-maintained data).

Only stations OpenStreetMap has a real position for are listed (names after the Wikipedia list of Karaj
metro stations); the others are left out until a position is known. Station 3 (Golshahr) and 4
(Mohammadshahr) are the existing Tehran-Karaj line stations. Everything here is inactive in the app: the
map draws it greyed with a "closed" mark, nothing else (routing, tracking, search) sees it.
"""
import csv
from pathlib import Path

OUT = Path(__file__).resolve().parent.parent / "data" / "seed" / "karaj"
NETWORK = "متروی کرج"

# name -> (id, lat, lon)   (new ids from 200; 3 and 4 are existing stations)
S = {
    "کمالشهر": (200, 35.8630738, 50.8777201),
    "میدان دانشگاه خوارزمی": (201, 35.847175, 50.915236),
    "خیابان آزادی": (202, 35.8433269, 50.9245511),
    "مؤسسه سرم‌سازی": (203, 35.8401911, 50.9322094),
    "چهل و پنج متری گلشهر": (204, 35.8367803, 50.9429863),
    "میانجاده": (205, 35.8344461, 50.9504114),
    "دهقان‌ویلا": (206, 35.8316551, 50.9594426),
    "رجایی‌شهر": (207, 35.828859, 50.9685367),
    "طالقانی": (208, 35.8221476, 50.9883193),
    "چهارراه مصباح": (209, 35.8022364, 50.9911683),
    "میدان امام حسین": (210, 35.7975009, 51.001571),
    "باغستان": (212, 35.8734377, 50.9652758),
    "زندان رجایی‌شهر": (213, 35.8622399, 50.9790431),
    "میدان دانشگاه": (214, 35.851225, 50.9837953),
    "میدان نبوت": (215, 35.8434648, 50.9892654),
    "پارسیان": (216, 35.8381595, 51.0006434),
    "میدان جانبازان": (217, 35.8267692, 51.0194644),
    "بلوار شورا": (218, 35.8176175, 51.0147062),
    "سه‌راه دانشکده": (219, 35.8086234, 51.0044682),
}
# "شهید سلطانی" is the other name of the Karaj station of the Tehran-Karaj line (station 5).
EXISTING = {"گلشهر": 3, "محمدشهر": 4, "شهید سلطانی": 5}

# line id, ref, colour, stations in order (Wikipedia order, unknown positions left out)
LINES = [
    ("karaj-2", "K2", "#8E24AA", "خط ۲ کرج", ["کمالشهر", "میدان دانشگاه خوارزمی", "خیابان آزادی", "مؤسسه سرم‌سازی", "چهل و پنج متری گلشهر",
        "میانجاده", "دهقان‌ویلا", "رجایی‌شهر", "طالقانی", "چهارراه مصباح", "میدان امام حسین", "شهید سلطانی"]),
    ("karaj-3", "K3", "#00897B", "خط ۳ کرج", ["باغستان", "زندان رجایی‌شهر", "میدان دانشگاه", "میدان نبوت", "پارسیان", "میدان جانبازان",
        "بلوار شورا", "سه‌راه دانشکده", "میدان امام حسین", "شهید سلطانی"]),
    ("karaj-4", "K4", "#F9A825", "خط ۴ کرج", ["باغستان", "چهل و پنج متری گلشهر", "گلشهر"]),
    ("karaj-5", "K5", "#6D4C41", "خط ۵ کرج", ["رجایی‌شهر", "محمدشهر"]),
    ("karaj-6", "K6", "#546E7A", "خط ۶ کرج", ["میدان امام حسین", "شهید سلطانی"]),
]


def sid(name):
    return EXISTING[name] if name in EXISTING else S[name][0]


def write(name, fields, rows):
    OUT.mkdir(parents=True, exist_ok=True)
    with (OUT / name).open("w", encoding="utf-8", newline="") as f:
        w = csv.writer(f)
        w.writerow(fields)
        w.writerows(rows)


write("lines.csv", ["id", "ref", "network", "name_fa", "name_en", "color"],
      [[i, r, NETWORK, n, f"Karaj line {r[1]}", c] for i, r, c, n, _ in LINES])
write("stations.csv", ["id", "name_fa", "name_en", "lat", "lon", "underground", "osm_ids"],
      [[i, n, "", la, lo, "", ""] for n, (i, la, lo) in S.items()])
write("routes.csv", ["id", "line_id", "osm_id", "name_fa", "name_en"],
      [[f"{i}-r", i, "", n, n] for i, _, _, n, _ in LINES])
# Line 2 runs between these four (Wikipedia, 1401-1404); the stations between them are passed without stopping.
OPEN_K2 = {"چهل و پنج متری گلشهر", "رجایی‌شهر", "طالقانی", "شهید سلطانی"}


def service(line, name):
    return 0 if line == "karaj-2" and name not in OPEN_K2 else 1


write("route_stops.csv", ["route_id", "seq", "station_id", "service"],
      [[f"{i}-r", k + 1, sid(name), service(i, name)] for i, _, _, _, names in LINES for k, name in enumerate(names)])
print("ok", len(S), "stations")

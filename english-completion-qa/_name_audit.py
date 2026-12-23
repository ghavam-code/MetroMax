import json
import re
from collections import Counter
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
g = json.loads((ROOT / "android/app/src/main/assets/guide/attractions.json").read_text(encoding="utf-8"))
persian = re.compile(r"[\u0600-\u06FF]")
bad = [p for p in g["places"] if persian.search(p.get("nEn", ""))]
print("places", len(g["places"]), "persian nEn", len(bad))
print("missing nEn", sum(1 for p in g["places"] if not p.get("nEn")))
print("desc without dEn", sum(1 for p in g["places"] if p.get("d") and not p.get("dEn")))
print("a without aEn", sum(1 for p in g["places"] if p.get("a") and not p.get("aEn")))
print("h without hEn", sum(1 for p in g["places"] if p.get("h") and not p.get("hEn")))
fac_p = [f for f in g.get("facilities", []) if persian.search(f.get("tEn", ""))]
print("facilities", len(g.get("facilities", [])), "persian tEn", len(fac_p))
tokens = Counter()
for p in g["places"]:
    for t in re.split(r"[\s،,()/]+", p["n"]):
        if t:
            tokens[t] += 1
print("unique tokens", len(tokens))
print("--- most common ---")
for t, n in tokens.most_common(80):
    print(n, t)
print("--- sample names ---")
for p in g["places"][80:100]:
    print(p["n"], "=>", p.get("nEn"))

# seed coverage
import csv
files = [
    ROOT / "data/seed/stations.csv",
    ROOT / "data/seed/karaj/stations.csv",
    ROOT / "data/seed/cities/mashhad/stations.csv",
    ROOT / "data/seed/cities/isfahan/stations.csv",
    ROOT / "data/seed/cities/shiraz/stations.csv",
    ROOT / "data/seed/cities/tabriz/stations.csv",
    ROOT / "data/seed/brt/stations.csv",
]
print("=== seed stations ===")
for f in files:
    rows = list(csv.DictReader(f.open(encoding="utf-8-sig")))
    empty = [r for r in rows if not (r.get("name_en") or "").strip()]
    print(f.parent.name if f.name == "stations.csv" else f.name, len(rows), "empty", len(empty))
print("=== seed routes ===")
rfiles = [
    ROOT / "data/seed/routes.csv",
    ROOT / "data/seed/karaj/routes.csv",
    ROOT / "data/seed/cities/mashhad/routes.csv",
    ROOT / "data/seed/cities/isfahan/routes.csv",
    ROOT / "data/seed/cities/shiraz/routes.csv",
    ROOT / "data/seed/cities/tabriz/routes.csv",
    ROOT / "data/seed/brt/routes.csv",
]
for f in rfiles:
    rows = list(csv.DictReader(f.open(encoding="utf-8-sig")))
    empty = [r for r in rows if not (r.get("name_en") or "").strip()]
    print(f, len(rows), "empty", len(empty))
    for r in rows[:3]:
        print(" ", r["name_fa"], "=>", r["name_en"])

"""Measure safe English reuse: whole names and single-token pairs only."""
import csv
import json
import re
import sys
from pathlib import Path

ROOT = Path(r"D:\ALL_Code\26_Mobile_APP_Metro")
sys.path.insert(0, str(ROOT / "tools"))
from poi_extract import display_name, normalize_name

guide = json.loads((ROOT / "android/app/src/main/assets/guide/attractions.json").read_text(encoding="utf-8"))
new = [p for p in guide["places"] if p.get("src") == "z"]
pairs = []
for path in (
    ROOT / "data/seed/map_place_english.csv",
    ROOT / "data/seed/stations.csv",
    ROOT / "data/seed/brt/stations.csv",
):
    if not path.exists():
        continue
    with path.open(encoding="utf-8-sig", newline="") as fh:
        for row in csv.DictReader(fh):
            fa = display_name(row.get("name_fa") or "")
            en = (row.get("name_en") or "").strip()
            if fa and en:
                pairs.append((fa, en))
for place in guide["places"]:
    if place.get("src") != "z" and place.get("n") and place.get("nEn"):
        pairs.append((display_name(place["n"]), place["nEn"]))

whole = {normalize_name(fa): en for fa, en in pairs}
token = {}
for fa, en in pairs:
    fa_toks = [t for t in re.split(r"\s+", fa) if t]
    en_toks = [t for t in re.split(r"\s+", en) if t]
    if len(fa_toks) == 1 and len(en_toks) == 1 and re.search(r"[A-Za-z]", en_toks[0]):
        token.setdefault(normalize_name(fa_toks[0]), en_toks[0])

full = partial = none = whole_hit = 0
unknown = {}
for place in new:
    name = display_name(place["n"])
    if normalize_name(name) in whole:
        whole_hit += 1
        full += 1
        continue
    toks = [t for t in re.split(r"\s+", name) if t]
    hit = 0
    for t in toks:
        key = normalize_name(t)
        if key in token or key in whole:
            hit += 1
        else:
            unknown[t] = unknown.get(t, 0) + 1
    if hit == len(toks):
        full += 1
    elif hit:
        partial += 1
    else:
        none += 1
print("new", len(new), "whole_hit", whole_hit, "full", full, "partial", partial, "none", none)
print("token", len(token), "whole", len(whole))
print("top_unknown", sorted(unknown.items(), key=lambda x: -x[1])[:20])

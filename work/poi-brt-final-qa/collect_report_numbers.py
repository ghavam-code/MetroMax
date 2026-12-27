"""Compact numbers for the final Persian report."""
import csv
import json
from collections import Counter
from pathlib import Path

ROOT = Path(r"D:\ALL_Code\26_Mobile_APP_Metro")
QA = ROOT / "work/poi-brt-final-qa"
raw = list(csv.DictReader((QA / "01-poi/poi_raw.csv").open(encoding="utf-8-sig")))
norm = list(csv.DictReader((QA / "01-poi/poi_normalized.csv").open(encoding="utf-8-sig")))
dups = list(csv.DictReader((QA / "01-poi/poi_duplicates.csv").open(encoding="utf-8-sig")))
shared = list(csv.DictReader((QA / "01-poi/poi_shared_coordinates.csv").open(encoding="utf-8-sig")))
invalid = list(csv.DictReader((QA / "01-poi/poi_invalid.csv").open(encoding="utf-8-sig")))
assign = list(csv.DictReader((QA / "02-assignment/poi_assignment.csv").open(encoding="utf-8-sig")))
guide = json.loads((ROOT / "android/app/src/main/assets/guide/attractions.json").read_text(encoding="utf-8"))
build = json.loads((QA / "04-guide/guide_build.json").read_text(encoding="utf-8"))
new = [p for p in guide["places"] if p.get("src") == "z"]
print("raw", len(raw), "norm", len(norm), "dups", len(dups), "shared", len(shared), "invalid", len(invalid))
print("assign", len(assign), "cols", assign[0].keys())
print("build", build)
print("new", len(new), "unique_poi", len({p.get("poi") for p in new}))
print("metro_new", sum(1 for p in new if p["s"] < 100000), "brt_new", sum(1 for p in new if p["s"] >= 100000))
print("brt_logical_stations", len({p["s"] for p in new if p["s"] >= 100000}))
print("missing_en", sum(1 for p in new if not str(p.get("nEn") or "").strip()))
far = 0
for row in assign:
    bd = row.get("brt_distance_m") or ""
    md = row.get("metro_distance_m") or ""
    b_ok = bd != "" and float(bd) < 500
    m_ok = md != "" and float(md) < 500
    if not b_ok and not m_ok:
        far += 1
print("far_neither_lt_500", far)
print("add_brt", sum(1 for r in assign if r.get("add_brt") == "1"))
print("add_metro", sum(1 for r in assign if r.get("add_metro") == "1"))
print("add_both", sum(1 for r in assign if r.get("add_brt") == "1" and r.get("add_metro") == "1"))
print("dup_status", Counter(r.get("duplicate_status") or r.get("dup") or "" for r in assign).most_common(8))
print("review", Counter(r.get("review_status") or r.get("needs_review") or "" for r in assign).most_common(8))

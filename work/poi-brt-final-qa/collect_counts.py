"""Print compact counts for the POI/guide QA report. Does not modify sources."""
import json
import os
import sqlite3
import zipfile
from collections import Counter
from pathlib import Path

ROOT = Path(r"D:\ALL_Code\26_Mobile_APP_Metro")
GUIDE = json.loads((ROOT / "android/app/src/main/assets/guide/attractions.json").read_text(encoding="utf-8"))
places = GUIDE["places"] if isinstance(GUIDE, dict) else GUIDE
print("guide_keys", list(GUIDE)[:12] if isinstance(GUIDE, dict) else type(GUIDE))
print("places", len(places))
print("facilities", len(GUIDE.get("facilities", [])) if isinstance(GUIDE, dict) else "?")
src = Counter(p.get("src") for p in places)
print("src", dict(src))
new = [p for p in places if p.get("src") == "z"]
print("new_z", len(new))
print("new_missing_en", sum(1 for p in new if not str(p.get("en") or p.get("nameEn") or "").strip()))
print("new_keys", sorted(new[0].keys()) if new else [])
print("old_kept_guess", sum(1 for p in places if p.get("src") != "z"))
# station ids
sids = set()
for p in places:
    for k in ("s", "sid", "station", "stationId"):
        if k in p:
            sids.add(p[k])
print("station_field_sample", {k: places[0].get(k) for k in places[0]})

apk = ROOT / "android/app/build/outputs/apk/user/debug/app-user-debug.apk"
if apk.exists():
    with zipfile.ZipFile(apk) as z:
        names = z.namelist()
        print("apk_has_old_sqlite", any("old_database" in n for n in names))
        print("apk_has_xlsx", any(n.endswith(".xlsx") for n in names))
        for n in names:
            if n.endswith("attractions.json") or n.endswith("brt_legacy_ids.csv") or n.endswith("brt_transfers.csv"):
                info = z.getinfo(n)
                print("apk", n, "compress", info.compress_size, "raw", info.file_size)

# unit test xml counts
for edition in ("testUserDebugUnitTest", "testAdminDebugUnitTest"):
    folder = ROOT / "android/app/build/test-results" / edition
    tests = fails = errors = skipped = 0
    newest = 0
    if folder.exists():
        for p in folder.glob("TEST-*.xml"):
            newest = max(newest, p.stat().st_mtime)
            text = p.read_text(encoding="utf-8", errors="replace")[:400]
            import re
            m = re.search(r'tests="(\d+)".*failures="(\d+)".*errors="(\d+)".*skipped="(\d+)"', text)
            if not m:
                m = re.search(r'tests="(\d+)" skipped="(\d+)" failures="(\d+)" errors="(\d+)"', text)
                if m:
                    tests += int(m.group(1)); skipped += int(m.group(2)); fails += int(m.group(3)); errors += int(m.group(4))
                continue
            tests += int(m.group(1)); fails += int(m.group(2)); errors += int(m.group(3)); skipped += int(m.group(4))
    print(edition, "tests", tests, "fail", fails, "err", errors, "skip", skipped, "mtime", newest)

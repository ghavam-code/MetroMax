import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
g = json.loads((ROOT / "android/app/src/main/assets/guide/attractions.json").read_text(encoding="utf-8"))
s = json.loads((ROOT / "android/app/src/main/assets/guide/stories.json").read_text(encoding="utf-8"))
print("places", len(g["places"]), "facilities", len(g["facilities"]))
print("sample places:")
for p in g["places"][:8]:
    print(" ", p["n"], "->", p.get("nEn"))
print("hours/access samples:")
for p in g["places"]:
    if p.get("h") or p.get("a"):
        print(" ", p.get("h"), "->", p.get("hEn"), "|", p.get("a"), "->", p.get("aEn"))
        break
print("desc samples:")
n = 0
for p in g["places"]:
    if p.get("d"):
        print(" ", p["d"][:60], "->", (p.get("dEn") or "")[:80])
        n += 1
        if n >= 5:
            break
print("facilities:")
for f in g["facilities"][:6]:
    print(" ", f["t"], "->", f.get("tEn"))
print("stories:")
for st in s["stories"][:4]:
    print(" ", st["n"], "->", st.get("nEn"), "|", st.get("whereEn", "")[:70])
    print("   ", (st.get("storyEn") or "")[:90])

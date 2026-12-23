import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
g = json.loads((ROOT / "android/app/src/main/assets/guide/attractions.json").read_text(encoding="utf-8"))
out = Path(__file__).with_name("_en_names.txt")
lines = [f"{p['n']} => {p['nEn']}" for p in g["places"]]
out.write_text("\n".join(lines) + "\n", encoding="utf-8")
fac = Path(__file__).with_name("_en_fac.txt")
fac.write_text("\n".join(f"{f['t']} => {f.get('tEn','')}" for f in g["facilities"] if f["k"]=="wc") + "\n", encoding="utf-8")
print("wrote", len(lines))

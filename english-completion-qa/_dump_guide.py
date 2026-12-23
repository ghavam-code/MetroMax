import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
g = json.loads((ROOT / "android/app/src/main/assets/guide/attractions.json").read_text(encoding="utf-8"))
out = ROOT / "work/english-completion-qa/_guide_dump.tsv"
lines = ["s\tc\tn\td\ta\th"]
for p in g["places"]:
    def clean(x):
        return (x or "").replace("\t", " ").replace("\n", " ")
    lines.append("\t".join([str(p["s"]), p["c"], clean(p["n"]), clean(p.get("d")), clean(p.get("a")), clean(p.get("h"))]))
out.write_text("\n".join(lines), encoding="utf-8")
print("places", len(g["places"]), "facilities", len(g["facilities"]))
print("unique access", sorted({p.get("a") for p in g["places"] if p.get("a")}))
print("unique hours", sorted({p.get("h") for p in g["places"] if p.get("h")}))
print("with desc", sum(1 for p in g["places"] if p.get("d")))

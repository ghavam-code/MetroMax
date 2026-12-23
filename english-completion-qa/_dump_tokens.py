import json
import re
from collections import Counter
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
g = json.loads((ROOT / "android/app/src/main/assets/guide/attractions.json").read_text(encoding="utf-8"))
tokens = Counter()
for p in g["places"]:
    for t in re.split(r"[\s،,()/]+", p["n"].replace("\u200c", " ")):
        if t:
            tokens[t] += 1
out = Path(__file__).with_name("_guide_tokens.txt")
lines = [f"{n}\t{t}" for t, n in tokens.most_common()]
out.write_text("\n".join(lines) + "\n", encoding="utf-8")
print("tokens", len(tokens), "wrote", out)

fac_tokens = Counter()
for f in g.get("facilities", []):
    for t in re.split(r"[\s،,()/\-–—]+", f["t"].replace("\u200c", " ")):
        if t:
            fac_tokens[t] += 1
out2 = Path(__file__).with_name("_facility_tokens.txt")
out2.write_text("\n".join(f"{n}\t{t}" for t, n in fac_tokens.most_common()) + "\n", encoding="utf-8")
print("facility tokens", len(fac_tokens))

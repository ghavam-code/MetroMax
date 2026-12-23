import json
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
book = json.loads((ROOT / "android/app/src/main/assets/guide/stories.json").read_text(encoding="utf-8"))
persian = re.compile(r"[\u0600-\u06FF]")
for s in book["stories"]:
    for k in ("nEn", "whereEn", "storyEn"):
        v = s.get(k, "")
        if k != "storyEn" or s.get("story"):
            if not str(v).strip() or persian.search(str(v)):
                print("bad", s["s"], k, v[:80] if v else "")
print("stories", len(book["stories"]))

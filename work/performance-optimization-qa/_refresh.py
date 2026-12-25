"""Read display refresh rate without changing it."""
import os
import re
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import _device as d

text = d.sh("dumpsys", "display")
hits = []
for line in text.splitlines():
    if re.search(r"refresh|fps|modeId|DisplayMode|mActiveMode|renderFrameRate", line, re.I):
        hits.append(line.strip())
out = os.path.join(d.ROOT, "benchmarks", "raw", "display-refresh.txt")
open(out, "w", encoding="utf-8").write("\n".join(hits[:80]) + "\n")
print("\n".join(hits[:40]))
print("WROTE", out)
print("TOP", d.top())

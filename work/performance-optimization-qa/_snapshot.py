"""Snapshot owner settings and the live screen. Screenshots only if MetroMax is top."""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import _device as d

pkg = sys.argv[1] if len(sys.argv) > 1 else "ir.metromax.debug"
label = sys.argv[2] if len(sys.argv) > 2 else "before-start"

print("TOP", d.top())
if "ir.metromax" not in d.top():
    d.launch(pkg)
    print("LAUNCHED", d.top())

if "ir.metromax" not in d.top():
    raise SystemExit("app not in front")

xml = d.dump()
out = os.path.join(d.ROOT, "benchmarks", "raw", label + "-ui.txt")
os.makedirs(os.path.dirname(out), exist_ok=True)
rows = []
for text, x1, y1, x2, y2 in d.nodes(xml):
    rows.append(f"{text}\t{x1},{y1}-{x2},{y2}")
open(out, "w", encoding="utf-8").write("\n".join(rows) + "\n")
print("UI", out, "nodes", len(rows))
for row in rows[:40]:
    print(row)
d.shot("before", label + ".png")

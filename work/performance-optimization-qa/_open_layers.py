"""Open the layer panel using the real gear bounds, then dump rows."""
import os
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import _device as d

d.require_app()
xml = None
hit = None
for attempt in range(4):
    xml = d.dump()
    print("ATTEMPT", attempt, "nodes", len(d.nodes(xml)), "bytes", len(xml))
    hit = d.find("لایه‌های نقشه", xml) or d.find("Map layers", xml) or d.find("لایه‌ها", xml)
    if hit:
        break
    time.sleep(0.8)
if not hit:
    raise SystemExit("no layers button")
print("GEAR", hit)
d.tap(hit[0], hit[1], 1.0)
time.sleep(0.6)
xml = d.dump()
out = os.path.join(d.ROOT, "benchmarks", "raw", "layers-panel.txt")
rows = []
for text, x1, y1, x2, y2 in d.nodes(xml):
    rows.append(f"{text}\t{x1},{y1}-{x2},{y2}")
open(out, "w", encoding="utf-8").write("\n".join(rows) + "\n")
print("\n".join(rows))
d.shot("before", "owner-layers-open.png")

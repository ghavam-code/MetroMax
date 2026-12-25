"""Print the live-map layer panel labels."""
import os
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import _device as d

d.require_app()
xml = d.dump()
if not d.find("نمایش کل شبکه", xml) and not d.find("Fit all", xml):
    hit = d.find("لایه‌های نقشه", xml) or d.find("Map layers", xml)
    if not hit:
        raise SystemExit("no layers button")
    d.tap(hit[0], hit[1], 0.8)
    time.sleep(0.4)
    xml = d.dump()
print("PANEL")
for text, x1, y1, x2, y2 in d.nodes(xml):
    print(f"{text}\t{x1},{y1}-{x2},{y2}")

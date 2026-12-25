"""Open the live-map layer panel, print rows, optionally toggle one, then close."""
import os
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import _device as d

TOGGLE = sys.argv[1] if len(sys.argv) > 1 else ""
SHOT = sys.argv[2] if len(sys.argv) > 2 else ""


def open_panel():
    xml = d.dump()
    hit = d.find("لایه‌ها", xml) or d.find("Layers", xml) or d.find("map_layers", xml)
    if not hit:
        # Gear sits at the bottom of the control rail.
        d.tap(662, 1392, 0.8)
    else:
        d.tap(hit[0], hit[1], 0.8)
    time.sleep(0.4)
    return d.dump()


d.require_app()
xml = open_panel()
print("PANEL")
for text, x1, y1, x2, y2 in d.nodes(xml):
    print(f"{text}\t{x1},{y1}-{x2},{y2}")
if TOGGLE:
    hit = d.find(TOGGLE, xml)
    if not hit:
        raise SystemExit("MISS toggle " + TOGGLE)
    d.tap(hit[0], hit[1], 1.0)
    print("TOGGLED", TOGGLE)
    time.sleep(0.6)
# Close the panel so measurements see the map, not the sheet.
xml = d.dump()
close = d.find("بستن", xml) or d.find("Close", xml) or d.find("لایه‌ها", xml)
if close:
    d.tap(close[0], close[1], 0.6)
else:
    d.tap(662, 1392, 0.6)
time.sleep(0.5)
if SHOT:
    d.shot("before", SHOT)
print("TOP", d.top())

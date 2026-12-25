"""Toggle one layer-panel row by its visible label, then close the panel."""
import os
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import _device as d

LABEL = sys.argv[1]


def dump_retry():
    xml = ""
    for _ in range(4):
        xml = d.dump()
        if len(d.nodes(xml)) >= 6:
            return xml
        time.sleep(0.6)
    return xml


d.require_app()
xml = dump_retry()
if not d.find("نمایش کل شبکه", xml):
    gear = d.find("لایه‌های نقشه", xml) or d.find("Map layers", xml) or d.find("بستن", xml)
    if not gear:
        raise SystemExit("no layers button")
    d.tap(gear[0], gear[1], 0.8)
    time.sleep(0.4)
    xml = dump_retry()
hit = d.find(LABEL, xml)
if not hit:
    raise SystemExit("MISS " + LABEL)
d.tap(hit[0], hit[1], 1.0)
time.sleep(0.5)
xml = dump_retry()
close = d.find("بستن", xml) or d.find("Close", xml)
if close:
    d.tap(close[0], close[1], 0.6)
print("TOGGLED", LABEL)

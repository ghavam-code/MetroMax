"""Close the layer panel if open, fit the whole network, leave the live map ready."""
import os
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import _device as d


def dump_retry():
    xml = ""
    for _ in range(4):
        xml = d.dump()
        if len(d.nodes(xml)) >= 6:
            return xml
        time.sleep(0.6)
    return xml


def close_panel(xml):
    hit = d.find("بستن", xml) or d.find("Close", xml)
    if hit and (d.find("نمایش کل شبکه", xml) or d.find("Show the whole network", xml)):
        d.tap(hit[0], hit[1], 0.7)
        return dump_retry()
    return xml


def open_panel(xml):
    if d.find("نمایش کل شبکه", xml) or d.find("Show the whole network", xml):
        return xml
    hit = (
        d.find("لایه‌های نقشه", xml)
        or d.find("Map layers", xml)
        or d.find("layers", xml)
    )
    if not hit:
        raise SystemExit("no layers button")
    d.tap(hit[0], hit[1], 0.8)
    time.sleep(0.4)
    return dump_retry()


d.require_app()
xml = close_panel(dump_retry())
xml = open_panel(xml)
fit = d.find("نمایش کل شبکه", xml) or d.find("Show the whole network", xml) or d.find("Fit", xml)
if not fit:
    raise SystemExit("no fit action")
d.tap(fit[0], fit[1], 1.2)
time.sleep(0.8)
xml = dump_retry()
close_panel(xml)
time.sleep(0.6)
print("READY", d.top())
if len(sys.argv) > 1:
    d.shot("before", sys.argv[1])

"""Turn names off then on so the map zooms to the readable station-name scale."""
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


def open_panel():
    xml = dump_retry()
    if d.find("نمایش کل شبکه", xml):
        return xml
    gear = d.find("لایه‌های نقشه", xml) or d.find("Map layers", xml) or d.find("بستن", xml)
    if not gear:
        raise SystemExit("no layers button")
    d.tap(gear[0], gear[1], 0.8)
    time.sleep(0.4)
    return dump_retry()


def tap_label(xml, label):
    hit = d.find(label, xml)
    if not hit:
        raise SystemExit("MISS " + label)
    d.tap(hit[0], hit[1], 1.0)
    time.sleep(0.5)
    return dump_retry()


def close_panel(xml):
    close = d.find("بستن", xml) or d.find("Close", xml)
    if close:
        d.tap(close[0], close[1], 0.6)


d.require_app()
xml = open_panel()
xml = tap_label(xml, "نام ایستگاه")
xml = open_panel()
xml = tap_label(xml, "نام ایستگاه")
time.sleep(1.0)
close_panel(dump_retry())
time.sleep(0.8)
print("READABLE", d.top())
if len(sys.argv) > 1:
    d.shot("before", sys.argv[1])

"""Search a station on the live map and open it. No trip."""
import os
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import _device as d

NAME = sys.argv[1]
SHOT = sys.argv[2] if len(sys.argv) > 2 else ""


def dump_retry():
    xml = ""
    for _ in range(4):
        xml = d.dump()
        if len(d.nodes(xml)) >= 4:
            return xml
        time.sleep(0.5)
    return xml


d.require_app()
xml = dump_retry()
close = d.find("بستن", xml) or d.find("Close", xml)
clear = d.find("پاک کردن جست‌وجو", xml) or d.find("Clear", xml)
if clear:
    d.tap(clear[0], clear[1], 0.4)
    xml = dump_retry()
elif close and d.find("نتیجه‌ای پیدا نشد", xml):
    d.tap(close[0], close[1], 0.5)
    xml = dump_retry()
hint = (
    d.find("ایستگاه، محله", xml)
    or d.find("Station, district", xml)
    or d.find("Tajrish", xml)
    or d.find("جست", xml)
)
if not hint:
    # The closed search bar has no content-desc; tap the known bar.
    d.tap(360, 250, 0.6)
else:
    d.tap(hint[0], hint[1], 0.6)
xml = dump_retry()
clear = d.find("پاک کردن جست‌وجو", xml) or d.find("Clear search", xml)
if clear:
    d.tap(clear[0], clear[1], 0.4)
d.adb("shell", "input", "text", NAME)
time.sleep(1.2)
xml = dump_retry()
hit = None
for text, x1, y1, x2, y2 in d.nodes(xml):
    if NAME.lower() in text.lower() and y1 > 280:
        hit = ((x1 + x2) // 2, (y1 + y2) // 2, text)
        break
if not hit:
    raise SystemExit("no result " + NAME + " nodes=" + str(d.nodes(xml)[:12]))
d.tap(hit[0], hit[1], 1.2)
time.sleep(1.0)
print("OPENED", NAME, hit[2], d.top())
if SHOT:
    d.shot("after", SHOT)

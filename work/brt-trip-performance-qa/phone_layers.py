# -*- coding: utf-8 -*-
"""Toggle live-map layers immediately after opening the panel."""
import re
import sys
import time

import phone_qa as q

WANTED = {
    "names": "نام ایستگاه‌ها",
    "brt": "اتوبوس تندرو",
    "trains": "قطارها طبق برنامه",
    "city": "نقشه‌ی جغرافیایی شهر",
}


def switches(xml):
    found = []
    for match in re.finditer(r"<node [^>]*>", xml):
        tag = match.group(0)
        if 'checkable="true"' not in tag:
            continue
        checked = 'checked="true"' in tag
        bounds = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', tag)
        if not bounds:
            continue
        x1, y1, x2, y2 = map(int, bounds.groups())
        found.append((checked, (x1 + x2) // 2, (y1 + y2) // 2, y1))
    found.sort(key=lambda item: item[3])
    return found


def open_panel():
    xml = q.dump()
    if "اتوبوس تندرو" not in xml:
        hit = q.find("لایه‌های نقشه", xml)
        if not hit:
            raise SystemExit("NO_LAYERS")
        q.tap(hit[0], hit[1], 0.5)
        xml = q.dump()
    return xml


def report(xml):
    rows = switches(xml)
    names = list(WANTED)
    for i, key in enumerate(names):
        if i < len(rows):
            print(key, "on" if rows[i][0] else "off", rows[i][1], rows[i][2])
        else:
            print(key, "missing")


cmd = sys.argv[1]
if cmd == "show":
    xml = open_panel()
    report(xml)
    q.shot(sys.argv[2] if len(sys.argv) > 2 else "layers.png")
elif cmd == "set":
    wanted = {part.split("=")[0]: part.split("=")[1] == "on" for part in sys.argv[2:]}
    xml = open_panel()
    rows = switches(xml)
    keys = list(WANTED)
    for i, key in enumerate(keys):
        if key not in wanted or i >= len(rows):
            continue
        checked, x, y, _ = rows[i]
        if checked != wanted[key]:
            q.tap(x, y, 0.45)
            xml = q.dump()
            rows = switches(xml)
    report(q.dump())
    q.shot("layers-set.png")
elif cmd == "close":
    xml = q.dump()
    if "اتوبوس تندرو" in xml:
        hit = q.find("بستن", xml) or q.find("لایه‌های نقشه", xml)
        if not hit:
            raise SystemExit("NO_CLOSE")
        q.tap(hit[0], hit[1], 0.5)
    q.shot(sys.argv[2] if len(sys.argv) > 2 else "layers-closed.png")
    xml = q.dump()
    print("OPEN" if "اتوبوس تندرو" in xml else "CLOSED")
elif cmd == "fit":
    xml = q.dump()
    if "اتوبوس تندرو" not in xml:
        hit = q.find("لایه‌های نقشه", xml)
        if not hit:
            raise SystemExit("NO_LAYERS")
        q.tap(hit[0], hit[1], 0.5)
        xml = q.dump()
    hit = q.find("نمایش کل شبکه", xml)
    if not hit:
        raise SystemExit("NO_FIT")
    q.tap(hit[0], hit[1], 0.8)
    q.shot(sys.argv[2] if len(sys.argv) > 2 else "fit.png")
else:
    raise SystemExit("unknown")

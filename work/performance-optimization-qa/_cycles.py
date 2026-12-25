"""Twenty navigations across live, trip and settings. Records memory before and after."""
import os
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import _device as d

PKG = sys.argv[1] if len(sys.argv) > 1 else "ir.metromax.debug"
PHASE = sys.argv[2] if len(sys.argv) > 2 else "after"
N = int(sys.argv[3]) if len(sys.argv) > 3 else 20


def mem():
    return d.sh("dumpsys", "meminfo", PKG)


def grab(text, name):
    import re
    match = re.search(rf"{re.escape(name)}:\s+(\d+)", text)
    return match.group(1) if match else "?"


def go(label):
    xml = d.dump()
    hit = d.find(label, xml, exact=True) or d.find(label, xml)
    if not hit:
        menu = d.find("منو", xml) or d.find("Menu", xml)
        if not menu:
            raise SystemExit("no menu for " + label)
        d.tap(menu[0], menu[1], 0.6)
        xml = d.dump()
        hit = d.find(label, xml, exact=True) or d.find(label, xml)
    if not hit:
        raise SystemExit("MISS " + label)
    d.tap(hit[0], hit[1], 0.7)


d.require_app()
before = mem()
pages = ["زنده", "سفر", "تنظیمات"]
for i in range(N):
    go(pages[i % 3])
    time.sleep(0.25)
after = mem()
out = os.path.join(d.ROOT, "benchmarks", PHASE, "C35-page-cycles.txt")
os.makedirs(os.path.dirname(out), exist_ok=True)
text = (
    f"cycles {N}\n"
    f"before_pss {grab(before,'TOTAL PSS')} before_graphics {grab(before,'Graphics')} before_rss {grab(before,'TOTAL RSS')}\n"
    f"after_pss {grab(after,'TOTAL PSS')} after_graphics {grab(after,'Graphics')} after_rss {grab(after,'TOTAL RSS')}\n"
)
open(out, "w", encoding="utf-8").write(text + "\nBEFORE\n" + before + "\nAFTER\n" + after)
print(text)

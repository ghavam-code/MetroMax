"""Open a bottom or menu section by its visible label."""
import os
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import _device as d

LABEL = sys.argv[1]
SHOT = sys.argv[2] if len(sys.argv) > 2 else ""

d.require_app()
xml = d.dump()
hit = d.find(LABEL, xml, exact=True) or d.find(LABEL, xml)
if not hit:
    menu = d.find("منو", xml) or d.find("Menu", xml)
    if menu:
        d.tap(menu[0], menu[1], 0.7)
        xml = d.dump()
        hit = d.find(LABEL, xml, exact=True) or d.find(LABEL, xml)
if not hit:
    raise SystemExit("MISS " + LABEL + " " + str([n[0] for n in d.nodes(xml)[:30]]))
d.tap(hit[0], hit[1], 1.0)
time.sleep(0.6)
print("OPEN", LABEL, d.top())
if SHOT:
    d.shot("after", SHOT)

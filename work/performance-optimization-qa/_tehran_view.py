"""Fit the network, pan Tehran to the centre, zoom in to a readable city view."""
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


d.require_app()
# Bring the dense Tehran cluster from the right of the fit-all view toward the centre.
d.swipe(560, 980, 260, 980, 420)
time.sleep(0.4)
xml = dump_retry()
plus = d.find("بزرگ‌نمایی نقشه", xml) or d.find("Zoom in", xml)
if not plus:
    raise SystemExit("no zoom in")
for _ in range(3):
    d.tap(plus[0], plus[1], 0.55)
time.sleep(0.8)
print("VIEW", d.top())
if len(sys.argv) > 1:
    d.shot("before", sys.argv[1])

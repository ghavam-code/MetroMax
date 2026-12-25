"""Zoom in with the plus button a fixed number of times."""
import os
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import _device as d

N = int(sys.argv[1]) if len(sys.argv) > 1 else 3
SHOT = sys.argv[2] if len(sys.argv) > 2 else ""

d.require_app()
xml = d.dump()
plus = d.find("بزرگ‌نمایی نقشه", xml) or d.find("Zoom in", xml)
if not plus:
    raise SystemExit("no zoom in")
for _ in range(N):
    d.tap(plus[0], plus[1], 0.5)
time.sleep(0.7)
print("ZOOMED", N, d.top())
if SHOT:
    d.shot("before", SHOT)

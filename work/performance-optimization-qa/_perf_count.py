"""Count MetroPerf events during one pan burst."""
import os
import sys
from collections import Counter

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import _device as d

d.require_app()
d.sh("dumpsys", "gfxinfo", "ir.metromax.debug", "reset")
d.adb("logcat", "-c")
for _ in range(6):
    d.swipe(180, 980, 520, 1180, 320)
    d.swipe(520, 1180, 180, 980, 320)
out = d.adb("logcat", "-d", "-s", "MetroPerf:D").stdout.decode("utf-8", "replace")
counts = Counter()
for line in out.splitlines():
    if "MetroPerf:" not in line:
        continue
    msg = line.split("MetroPerf:", 1)[1].strip().split()[0]
    counts[msg] += 1
print("COUNTS", dict(counts))
gfx = d.sh("dumpsys", "gfxinfo", "ir.metromax.debug")
for line in gfx.splitlines():
    if any(key in line for key in ("Total frames", "Janky frames:", "50th percentile", "Slow UI")):
        print(line.strip())

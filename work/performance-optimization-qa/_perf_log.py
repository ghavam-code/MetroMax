"""One pan burst, then MetroPerf draw counters."""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import _device as d
import importlib.util

d.require_app()
d.adb("logcat", "-c")
for _ in range(6):
    d.swipe(180, 980, 520, 1180, 320)
    d.swipe(520, 1180, 180, 980, 320)
out = d.adb("logcat", "-d", "-s", "MetroPerf:D").stdout.decode("utf-8", "replace")
print(out)

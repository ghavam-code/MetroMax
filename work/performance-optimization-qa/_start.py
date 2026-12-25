"""Cold and warm start timings. Does not clear app data."""
import os
import re
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import _device as d

PKG = sys.argv[1] if len(sys.argv) > 1 else "ir.metromax.debug"
PHASE = sys.argv[2] if len(sys.argv) > 2 else "before"
OUT = os.path.join(d.ROOT, "benchmarks", PHASE, "starts.txt")
os.makedirs(os.path.dirname(OUT), exist_ok=True)

rows = []
# Cold: force-stop then start -W. Not a data wipe.
d.adb("shell", "am", "force-stop", PKG)
time.sleep(1.2)
cold = d.sh("am", "start", "-W", "-n", f"{PKG}/ir.metromax.LauncherPro")
rows.append("COLD\n" + cold)
time.sleep(6)
# Warm: home then start again.
d.adb("shell", "input", "keyevent", "3")
time.sleep(1.5)
warm = d.sh("am", "start", "-W", "-n", f"{PKG}/ir.metromax.LauncherPro")
rows.append("WARM\n" + warm)
time.sleep(3)
text = "\n".join(rows)
open(OUT, "w", encoding="utf-8").write(text)
print(text)
print("TOP", d.top())

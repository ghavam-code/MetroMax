"""Screen off without a trip. Restores the screen and the app afterwards."""
import os
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import _device as d

PKG = sys.argv[1] if len(sys.argv) > 1 else "ir.metromax.debug"
PHASE = sys.argv[2] if len(sys.argv) > 2 else "after"
SECONDS = float(sys.argv[3]) if len(sys.argv) > 3 else 120.0

pid = d.sh("pidof", PKG).strip().split()
if not pid:
    raise SystemExit("app not running")
p = pid[0]


def ticks(pid):
    s = d.sh("cat", f"/proc/{pid}/stat")
    f = s[s.rindex(")") + 2:].split()
    return int(f[11]) + int(f[12])


cpu0 = ticks(p)
d.adb("shell", "input", "keyevent", "223")  # SLEEP
time.sleep(1.5)
t0 = time.time()
time.sleep(SECONDS)
elapsed = time.time() - t0
alive = d.sh("pidof", PKG).strip().split()
cpu1 = ticks(alive[0]) if alive else cpu0
cpu_pct = 100.0 * (cpu1 - cpu0) / 100.0 / max(elapsed, 0.001)
d.adb("shell", "input", "keyevent", "224")  # WAKEUP
time.sleep(0.8)
d.adb("shell", "wm", "dismiss-keyguard")
time.sleep(0.5)
d.launch(PKG)
text = f"pkg {PKG}\nphase {PHASE}\nscreenoff_s {elapsed:.1f}\ncpu_pct {cpu_pct:.2f}\nalive {bool(alive)}\n"
out = os.path.join(d.ROOT, "benchmarks", PHASE, "C33-screenoff.txt")
os.makedirs(os.path.dirname(out), exist_ok=True)
open(out, "w", encoding="utf-8").write(text)
print(text)
print("TOP", d.top())

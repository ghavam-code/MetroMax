"""Five minutes in background without a trip. Restores the app afterwards."""
import os
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import _device as d

PKG = sys.argv[1] if len(sys.argv) > 1 else "ir.metromax.debug"
PHASE = sys.argv[2] if len(sys.argv) > 2 else "before"
SECONDS = float(sys.argv[3]) if len(sys.argv) > 3 else 300.0

pid = d.sh("pidof", PKG).strip().split()
if not pid:
    raise SystemExit("app not running")
p = pid[0]


def ticks(pid):
    s = d.sh("cat", f"/proc/{pid}/stat")
    f = s[s.rindex(")") + 2:].split()
    return int(f[11]) + int(f[12])


mem0 = d.sh("dumpsys", "meminfo", PKG)
cpu0 = ticks(p)
d.adb("shell", "input", "keyevent", "3")
time.sleep(2)
t0 = time.time()
time.sleep(SECONDS)
elapsed = time.time() - t0
alive = d.sh("pidof", PKG).strip().split()
cpu1 = ticks(alive[0]) if alive else cpu0
mem1 = d.sh("dumpsys", "meminfo", PKG) if alive else ""
cpu_pct = 100.0 * (cpu1 - cpu0) / 100.0 / max(elapsed, 0.001)
text = (
    f"pkg {PKG}\nphase {PHASE}\nbackground_s {elapsed:.1f}\n"
    f"cpu_pct {cpu_pct:.2f}\nalive {bool(alive)}\n\nMEM0\n{mem0}\nMEM1\n{mem1}\n"
)
out = os.path.join(d.ROOT, "benchmarks", PHASE, "C32-background-5min.txt")
os.makedirs(os.path.dirname(out), exist_ok=True)
open(out, "w", encoding="utf-8").write(text)
print(f"background_s {elapsed:.1f} cpu_pct {cpu_pct:.2f} alive {bool(alive)}")
d.launch(PKG)
print("TOP", d.top())

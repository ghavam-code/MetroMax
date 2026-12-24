"""gfxinfo framestats and meminfo on user Debug live map. No trip."""
import re
import sys
import time

sys.path.insert(0, r"D:\ALL_Code\26_Mobile_APP_Metro\work\english-final-closure-qa")
import _qa as q

PKG = sys.argv[1] if len(sys.argv) > 1 else "ir.metromax.debug"
OUT = sys.argv[2] if len(sys.argv) > 2 else "perf.txt"


def sh(*args):
    return q.adb("shell", *args).stdout.decode("utf-8", "replace")


q.require_app()
sh("dumpsys", "gfxinfo", PKG, "reset")
t0 = time.time()
for _ in range(6):
    q.swipe(180, 980, 520, 1180, 320)
    q.swipe(520, 1180, 180, 980, 320)
elapsed = time.time() - t0
g = sh("dumpsys", "gfxinfo", PKG)
fs = sh("dumpsys", "gfxinfo", PKG, "framestats")
m = sh("dumpsys", "meminfo", PKG)
frames = re.search(r"Total frames rendered: (\d+)", g)
janky = re.search(r"Janky frames: (\d+) \(([\d.]+)%\)", g)
p50 = re.search(r"50th percentile: (\d+)ms", g)
p90 = re.search(r"90th percentile: (\d+)ms", g)
p99 = re.search(r"99th percentile: (\d+)ms", g)
pss = re.search(r"TOTAL PSS:\s+(\d+)", m)
# framestats: IntendedVsync, Vsync, FrameCompleted in ns after header
rows = []
for line in fs.splitlines():
    parts = line.split(",")
    if len(parts) >= 14 and parts[0].strip().isdigit():
        try:
            intended = int(parts[2])
            completed = int(parts[16])
            if completed > intended > 0:
                rows.append((completed - intended) / 1e6)
        except ValueError:
            pass
rows.sort()
def pct(p):
    if not rows:
        return "?"
    i = min(len(rows) - 1, int(round((p / 100) * (len(rows) - 1))))
    return f"{rows[i]:.1f}"

text = "\n".join([
    f"pkg {PKG}",
    f"elapsed_s {elapsed:.1f}",
    f"frames {frames.group(1) if frames else '?'}",
    f"janky {janky.group(0) if janky else '?'}",
    f"p50 {p50.group(1) if p50 else '?'}",
    f"p90 {p90.group(1) if p90 else '?'}",
    f"p99 {p99.group(1) if p99 else '?'}",
    f"pss_kb {pss.group(1) if pss else '?'}",
    f"framestats_n {len(rows)}",
    f"framestats_p50_ms {pct(50)}",
    f"framestats_p90_ms {pct(90)}",
    f"framestats_p99_ms {pct(99)}",
    f"framestats_over_16ms {sum(1 for x in rows if x > 16.7)}",
])
path = q.ROOT + "\\" + OUT
open(path, "w", encoding="utf-8").write(text + "\n")
print(text)

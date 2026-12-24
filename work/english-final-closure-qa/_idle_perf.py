"""Idle gfxinfo on the live map. No trip."""
import re
import sys
import time

sys.path.insert(0, r"D:\ALL_Code\26_Mobile_APP_Metro\work\english-final-closure-qa")
import _qa as q

PKG = sys.argv[1] if len(sys.argv) > 1 else "ir.metromax.debug"
OUT = sys.argv[2] if len(sys.argv) > 2 else "perf-idle.txt"
SECONDS = float(sys.argv[3]) if len(sys.argv) > 3 else 8.0


def sh(*args):
    return q.adb("shell", *args).stdout.decode("utf-8", "replace")


q.require_app()
sh("dumpsys", "gfxinfo", PKG, "reset")
time.sleep(SECONDS)
g = sh("dumpsys", "gfxinfo", PKG)
m = sh("dumpsys", "meminfo", PKG)
frames = re.search(r"Total frames rendered: (\d+)", g)
janky = re.search(r"Janky frames: (\d+) \(([\d.]+)%\)", g)
p50 = re.search(r"50th percentile: (\d+)ms", g)
p90 = re.search(r"90th percentile: (\d+)ms", g)
p99 = re.search(r"99th percentile: (\d+)ms", g)
pss = re.search(r"TOTAL PSS:\s+(\d+)", m)
text = "\n".join([
    f"pkg {PKG}",
    f"idle_s {SECONDS:.1f}",
    f"frames {frames.group(1) if frames else '?'}",
    f"janky {janky.group(0) if janky else '?'}",
    f"p50 {p50.group(1) if p50 else '?'}",
    f"p90 {p90.group(1) if p90 else '?'}",
    f"p99 {p99.group(1) if p99 else '?'}",
    f"pss_kb {pss.group(1) if pss else '?'}",
])
open(q.ROOT + "\\" + OUT, "w", encoding="utf-8").write(text + "\n")
print(text)
print(g.split("HISTOGRAM")[0])

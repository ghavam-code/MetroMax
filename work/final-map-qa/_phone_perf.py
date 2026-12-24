"""Bounded gfxinfo/meminfo on user Debug. Temporary, not for Git. No trip."""
import re
import time

from _phone_qa import ADB, SERIAL, adb, swipe, require_app

PKG = "ir.metromax.debug"


def sh(*args):
    return adb("shell", *args).stdout.decode("utf-8", "replace")


require_app()
adb("shell", "am", "start", "-n", "ir.metromax.debug/ir.metromax.LauncherPro")
time.sleep(2)
require_app()
sh("dumpsys", "gfxinfo", PKG, "reset")
t0 = time.time()
for _ in range(6):
    swipe(150, 1000, 550, 1250, 350)
    swipe(550, 1250, 150, 1000, 350)
elapsed = time.time() - t0
g = sh("dumpsys", "gfxinfo", PKG)
m = sh("dumpsys", "meminfo", PKG)
frames = re.search(r"Total frames rendered: (\d+)", g)
janky = re.search(r"Janky frames: (\d+) \(([\d.]+)%\)", g)
p50 = re.search(r"50th percentile: (\d+)ms", g)
p90 = re.search(r"90th percentile: (\d+)ms", g)
p99 = re.search(r"99th percentile: (\d+)ms", g)
pss = re.search(r"TOTAL PSS:\s+(\d+)", m)
print("elapsed_s", round(elapsed, 1))
print("frames", frames.group(1) if frames else "?")
print("janky", janky.group(0) if janky else "?")
print("p50", p50.group(1) if p50 else "?")
print("p90", p90.group(1) if p90 else "?")
print("p99", p99.group(1) if p99 else "?")
print("pss_kb", pss.group(1) if pss else "?")

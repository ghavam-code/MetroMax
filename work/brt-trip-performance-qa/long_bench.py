# -*- coding: utf-8 -*-
"""Timed pan, idle, background and screen-off measurements. Serial stays local."""
import os
import re
import subprocess
import sys
import time

ADB = r"D:\DevTools\Android\sdk\platform-tools\adb.exe"
SERIAL = "A9SSBB4B12109658"
ROOT = r"D:\ALL_Code\26_Mobile_APP_Metro\work\brt-trip-performance-qa"
PKG = "ir.metromax.debug"
KIND = sys.argv[1]
SCENARIO = sys.argv[2]
SECONDS = float(sys.argv[3])
PHASE = "after"
OUT_DIR = os.path.join(ROOT, "benchmarks", PHASE)
RAW_DIR = os.path.join(ROOT, "benchmarks", "raw")
os.makedirs(OUT_DIR, exist_ok=True)
os.makedirs(RAW_DIR, exist_ok=True)
ENV = dict(os.environ, PYTHONIOENCODING="utf-8")


def adb(*args):
    return subprocess.run([ADB, "-s", SERIAL, *args], capture_output=True, env=ENV)


def sh(*args):
    return adb("shell", *args).stdout.decode("utf-8", "replace")


def top():
    for line in sh("dumpsys", "activity", "activities").splitlines():
        if "topResumedActivity" in line:
            return line
    return ""


def require_app():
    activity = top()
    if "ir.metromax" not in activity:
        raise SystemExit("REFUSED not MetroMax: " + activity)


def pid():
    text = sh("pidof", PKG).strip().split()
    return text[0] if text else ""


def ticks(p):
    s = sh("cat", f"/proc/{p}/stat")
    f = s[s.rindex(")") + 2:].split()
    return int(f[11]) + int(f[12])


def parse_mem(text):
    def grab(name):
        match = re.search(rf"{re.escape(name)}:\s+(\d+)", text)
        return int(match.group(1)) if match else -1
    return {
        "pss_kb": grab("TOTAL PSS"),
        "rss_kb": grab("TOTAL RSS"),
        "java_kb": grab("Java Heap"),
        "native_kb": grab("Native Heap"),
        "graphics_kb": grab("Graphics"),
    }


def parse_gfx(text):
    def grab(pattern):
        match = re.search(pattern, text)
        return match.group(1) if match else "?"
    frames = grab(r"Total frames rendered: (\d+)")
    janky = re.search(r"Janky frames: (\d+) \(([\d.]+)%\)", text)
    return {
        "frames": frames,
        "janky_n": janky.group(1) if janky else "?",
        "janky_pct": janky.group(2) if janky else "?",
        "p50": grab(r"50th percentile: (\d+)ms"),
        "p90": grab(r"90th percentile: (\d+)ms"),
        "p95": grab(r"95th percentile: (\d+)ms"),
        "p99": grab(r"99th percentile: (\d+)ms"),
    }


def swipe(x1, y1, x2, y2, ms=350):
    require_app()
    adb("shell", "input", "swipe", str(x1), str(y1), str(x2), str(y2), str(ms))
    time.sleep(0.15)


def pan():
    for _ in range(6):
        swipe(180, 980, 520, 1180, 320)
        swipe(520, 1180, 180, 980, 320)


def write(elapsed, cpu_pct, g, m, gfx, mem):
    lines = [
        f"pkg {PKG}",
        f"scenario {SCENARIO}",
        f"phase {PHASE}",
        f"kind {KIND}",
        f"elapsed_s {elapsed:.2f}",
        f"cpu_pct {cpu_pct:.1f}",
    ]
    if g:
        lines += [
            f"frames {g['frames']}", f"janky_n {g['janky_n']}", f"janky_pct {g['janky_pct']}",
            f"p50 {g['p50']}", f"p90 {g['p90']}", f"p95 {g['p95']}", f"p99 {g['p99']}",
        ]
    lines += [
        f"pss_kb {m['pss_kb']}", f"rss_kb {m['rss_kb']}", f"java_kb {m['java_kb']}",
        f"native_kb {m['native_kb']}", f"graphics_kb {m['graphics_kb']}",
    ]
    summary = "\n".join(lines) + "\n"
    open(os.path.join(OUT_DIR, f"{SCENARIO}.txt"), "w", encoding="utf-8").write(summary)
    if gfx:
        open(os.path.join(RAW_DIR, f"{PHASE}-{SCENARIO}-gfx.txt"), "w", encoding="utf-8").write(gfx)
    open(os.path.join(RAW_DIR, f"{PHASE}-{SCENARIO}-mem.txt"), "w", encoding="utf-8").write(mem)
    print(summary)


if KIND in ("pan", "idle"):
    require_app()
    p = pid()
    if not p:
        raise SystemExit("no pid")
    sh("dumpsys", "gfxinfo", PKG, "reset")
    cpu0 = ticks(p)
    t0 = time.time()
    if KIND == "pan":
        end = t0 + SECONDS
        while time.time() < end:
            pan()
    else:
        time.sleep(SECONDS)
    elapsed = time.time() - t0
    cpu1 = ticks(pid() or p)
    gfx = sh("dumpsys", "gfxinfo", PKG)
    mem = sh("dumpsys", "meminfo", PKG)
    write(elapsed, 100.0 * (cpu1 - cpu0) / 100.0 / max(elapsed, 0.001), parse_gfx(gfx), parse_mem(mem), gfx, mem)
elif KIND in ("background", "screenoff"):
    require_app()
    p = pid()
    cpu0 = ticks(p)
    t0 = time.time()
    if KIND == "screenoff":
        adb("shell", "input", "keyevent", "26")
    else:
        adb("shell", "input", "keyevent", "3")
    time.sleep(SECONDS)
    elapsed = time.time() - t0
    cpu1 = ticks(p)
    mem = sh("dumpsys", "meminfo", PKG)
    write(elapsed, 100.0 * (cpu1 - cpu0) / 100.0 / max(elapsed, 0.001), None, parse_mem(mem), "", mem)
    if KIND == "screenoff":
        adb("shell", "input", "keyevent", "26")
        time.sleep(0.8)
        adb("shell", "wm", "dismiss-keyguard")
    adb("shell", "am", "start", "-n", "ir.metromax.debug/ir.metromax.ui.MainActivity")
    time.sleep(1.5)
    print("TOP", top())
else:
    raise SystemExit("unknown kind")

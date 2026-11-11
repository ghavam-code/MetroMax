"""Measures MetroMax on the phone: CPU per scenario (from /proc/PID/stat), frames (gfxinfo), memory (meminfo), cold start."""
import re, sys, time
sys.path.insert(0, __import__("os").path.dirname(__import__("os").path.abspath(__file__)))
import adb_ui as ui

PKG = "ir.metroyab"
sh = lambda *a: ui.adb("shell", *a)
T = lambda s: re.findall(r'text="([^"]+)"', s)


def pid():
    return sh("pidof", PKG).strip().split(" ")[0]


def top_is_app():
    return PKG in sh("dumpsys", "activity", "activities", "|", "grep", "topResumedActivity")


def ticks(p):
    s = sh("cat", f"/proc/{p}/stat")
    f = s[s.rindex(")") + 2:].split()
    return int(f[11]) + int(f[12])


def threads(p):
    out = {}
    for line in sh("top", "-H", "-b", "-n", "1", "-p", p, "-o", "TID,%CPU,CMD", "-s", "2").split("\n"):
        m = re.match(r"\s*(\d+)\s+([\d.]+)\s+(.+)", line)
        if m and float(m.group(2)) > 0:
            out[m.group(3).strip()] = out.get(m.group(3).strip(), 0) + float(m.group(2))
    return sorted(out.items(), key=lambda x: -x[1])[:6]


def cpu(seconds, label, during=None):
    p = pid()
    sh("dumpsys", "gfxinfo", PKG, "reset")
    a, t0 = ticks(p), time.time()
    if during:
        during()
    rest = seconds - (time.time() - t0)
    if rest > 0:
        time.sleep(rest)
    b, t1 = ticks(p), time.time()
    th = threads(p)
    g = sh("dumpsys", "gfxinfo", PKG)
    frames = re.search(r"Total frames rendered: (\d+)", g)
    janky = re.search(r"Janky frames: (\d+) \(([\d.]+)%\)", g)
    p50 = re.search(r"50th percentile: (\d+)ms", g)
    p90 = re.search(r"90th percentile: (\d+)ms", g)
    p99 = re.search(r"99th percentile: (\d+)ms", g)
    n = int(frames.group(1)) if frames else 0
    print(f"{label:46s} cpu {100 * (b - a) / 100 / (t1 - t0):5.1f}%  frames {n:4d} ({n / (t1 - t0):4.1f}/s)"
          f"  janky {janky.group(2) if janky else '-'}%  p50/p90/p99 {p50.group(1) if p50 else '-'}/{p90.group(1) if p90 else '-'}/{p99.group(1) if p99 else '-'} ms")
    print("      threads:", ", ".join(f"{k} {v:.0f}%" for k, v in th))


def mem(label):
    m = sh("dumpsys", "meminfo", PKG)
    def g(name):
        r = re.search(rf"{name}:\s+(\d+)", m)
        return int(r.group(1)) // 1024 if r else -1
    print(f"{label:46s} PSS total {g('TOTAL PSS')} MB | java {g('Java Heap')} native {g('Native Heap')} graphics {g('Graphics')} code {g('Code')} other {g('Private Other')}")


def tap_text(text, last=False):
    s = ui.dump()
    hits = [m for m in re.finditer(r'text="([^"]*)"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', s) if text in m.group(1)]
    if not hits:
        return False
    m = hits[-1] if last else hits[0]
    sh("input", "tap", str((int(m.group(2)) + int(m.group(4))) // 2), str((int(m.group(3)) + int(m.group(5))) // 2))
    return True


def menu(item):
    sh("input", "tap", "672", "128"); time.sleep(1.5)
    sh("input", "swipe", "400", "500", "400", "1400", "300"); time.sleep(1)
    s = ui.dump()
    hits = [m for m in re.finditer(r'text="([^"]*)"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', s) if (m.group(1) == item if item in ("سفر", "زنده") else item in m.group(1))]
    if not hits:
        sh("input", "keyevent", "BACK"); return False
    m = hits[-1]
    sh("input", "tap", str((int(m.group(2)) + int(m.group(4))) // 2), str((int(m.group(3)) + int(m.group(5))) // 2)); time.sleep(2.5)
    return True


def pan():
    for _ in range(6):
        sh("input", "swipe", "150", "1000", "550", "1250", "350")
        sh("input", "swipe", "550", "1250", "150", "1000", "350")


# ---- cold start
sh("am", "force-stop", PKG); time.sleep(1)
out = sh("am", "start", "-W", "-n", f"{PKG}/.ui.MainActivity")
if "Error" in out:
    out = sh("monkey", "-p", PKG, "-c", "android.intent.category.LAUNCHER", "1")
print("cold start:", re.findall(r"(TotalTime|WaitTime): (\d+)", out))
time.sleep(8)
assert top_is_app(), "MetroMax is not in front"
mem("after start (live map)")
cpu(30, "A. live map, idle, screen on")
cpu(12, "B. live map, panning", pan)
# layers: BRT + city map on
tap_text("B") ; time.sleep(1)
sh("input", "tap", "662", "1392"); time.sleep(4)
cpu(20, "C. map with BRT + streets, idle")
cpu(12, "D. map with BRT + streets, panning", pan)
mem("with BRT + streets")
sh("input", "tap", "662", "1392"); time.sleep(1); tap_text("B"); time.sleep(1)
for name in ("معرفی ایستگاه", "فروشگاه", "رقابت قهرمانان", "پروفایل", "تنظیمات"):
    if menu(name):
        cpu(8, f"E. section {name}, scrolling", lambda: [sh("input", "swipe", "400", "1300", "400", "500", "300") for _ in range(4)])
mem("after visiting sections")
# ---- tracking
menu("زنده")
menu("سفر")
tap_text("انتخاب"); time.sleep(2.5); tap_text("بسیج"); time.sleep(2.5); tap_text("شروع سفر"); time.sleep(6)
print("tracking:", "TrackingService" in sh("dumpsys", "activity", "services", PKG))
cpu(30, "F. tracking on, trip screen in front")
menu("زنده")
cpu(30, "G. tracking on, live map in front")
mem("tracking, live map")
sh("input", "keyevent", "HOME"); time.sleep(3)
cpu(60, "H. tracking on, app in background")
mem("tracking, background")
sh("monkey", "-p", PKG, "-c", "android.intent.category.LAUNCHER", "1"); time.sleep(4)
assert top_is_app()
menu("سفر")
tap_text("لغو سفر"); time.sleep(2); tap_text("لغو سفر", last=True); time.sleep(5)
print("tracking after cancel:", "TrackingService" in sh("dumpsys", "activity", "services", PKG))

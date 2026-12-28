"""Measures MetroMax on the phone: CPU per scenario (from /proc/PID/stat), frames (gfxinfo), memory (meminfo), cold start."""
import re, sys, time
sys.path.insert(0, __import__("os").path.dirname(__import__("os").path.abspath(__file__)))
import adb_ui as ui

PKG = "ir.metromax"
sh = lambda *a: ui.adb("shell", *a)
T = lambda s: re.findall(r'text="([^"]+)"', s)


def pid():
    return sh("pidof", PKG).strip().split(" ")[0]


def top_is_app():
    return PKG + "/" in sh("dumpsys", "window", "|", "grep", "mCurrentFocus")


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




def legacy_scenarios():
    """Original interactive test, including a trip. Only for a dedicated emulator."""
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


def metrics(frames, memory):
    """Missing percentiles on a static screen are not zero-latency frames."""
    def number(pattern, source):
        match = re.search(pattern, source)
        return float(match.group(1)) if match else None

    totals = re.search(r"(?m)^\s*TOTAL\s+(\d+)\s+(\d+)\s+(\d+)", memory)
    n = number(r"Total frames rendered: (\d+)", frames)
    return {
        "frames": n,
        "p50_ms": number(r"50th percentile: (\d+)ms", frames) if n else None,
        "p95_ms": number(r"95th percentile: (\d+)ms", frames) if n else None,
        "jank_pct": number(r"Janky frames: \d+ \(([\d.]+)%", frames) if n else None,
        "swap_pss_kb": number(r"TOTAL SWAP PSS:\s+(\d+)", memory),
        "rss_kb": number(r"TOTAL RSS:\s+(\d+)", memory),
        "private_dirty_kb": int(totals[2]) if totals else None,
        "private_clean_kb": int(totals[3]) if totals else None,
        "java_kb": number(r"Java Heap:\s+(\d+)", memory),
        "code_kb": number(r"Code:\s+(\d+)", memory),
        "stack_kb": number(r"Stack:\s+(\d+)", memory),
        "other_mmap_kb": number(r"Other mmap\s+(\d+)", memory),
        "dex_kb": number(r"\.dex mmap\s+(\d+)", memory),
        "pss_kb": number(r"TOTAL PSS:\s+(\d+)", memory),
        "native_kb": number(r"Native Heap:\s+(\d+)", memory),
        "graphics_kb": number(r"Graphics:\s+(\d+)", memory),
    }


def trace_summary(trace, tids):
    """Count scheduler wakeup events for the sampled process only, excluding unrelated system events."""
    from collections import Counter
    wakes, sections = Counter(), Counter()
    for line in trace.splitlines():
        match = re.search(r"sched_wakeup(?:_new)?: .*?\bpid=(\d+)\b", line)
        if match and match[1] in tids:
            wakes[tids[match[1]][2]] += 1
        marker = re.search(r"tracing_mark_write: B\|(\d+)\|([a-zA-Z0-9._:$ ]+)", line)
        if marker and marker[1] in tids:
            for label in ("Choreographer", "DrawFrame", "performTraversals", "GC", "inflate", "dispatchInputEvent"):
                if label in marker[2]:
                    sections[label] += 1
    return dict(wakeups=dict(wakes) if "sched_wakeup:" in trace else None,
                sections=dict(sections), overwritten="entries-in-buffer/entries-written" in trace and
                any(a != b for a, b in re.findall(r"entries-in-buffer/entries-written:\s*(\d+)/(\d+)", trace)))


def task_times(process):
    """Read cumulative per-thread runtime and scheduling counts. A dispatch is not a hardware wakeup."""
    if not process.isdigit():
        raise ValueError("Invalid process")
    result = {}
    text = sh(f'for d in /proc/{process}/task/*; do read stat < "$d/schedstat" && read name < "$d/comm" && echo "${{d##*/}} $stat $name"; done')
    for line in text.splitlines():
        match = re.fullmatch(r"(\d+) (\d+) (\d+) (\d+) (.+)", line.strip())
        if match:
            tid, runtime, _, count, name = match.groups()
            result[tid] = (int(runtime), int(count), "main" if tid == process else name)
    return result


def thread_delta(before, after):
    """Account for surviving threads only. Keep the process total independent of thread churn."""
    totals = {}
    for tid in before.keys() & after.keys():
        runtime, switches, name = after[tid]
        old, previous, _ = before[tid]
        if runtime < old or switches < previous:
            continue
        row = totals.setdefault(name, [0, 0])
        row[0] += runtime - old
        row[1] += switches - previous
    return [{"thread": name, "cpu_ms": round(ns / 1e6, 2), "dispatches": count}
            for name, (ns, count) in sorted(totals.items(), key=lambda row: -row[1][0])[:10]]


def sample(seconds, move=False, profile=False):
    process = pid()
    if not process.isdigit():
        raise SystemExit("Open the selected Debug app first")
    hz = int(sh("getconf", "CLK_TCK"))
    before = task_times(process) if profile else {}
    sh("dumpsys", "gfxinfo", PKG, "reset")
    start = ticks(process)
    begin = time.monotonic()
    if move:
        for _ in range(3):
            for start_x, end_x in ((240, 460), (460, 240)):
                if not top_is_app():
                    raise SystemExit("Map lost foreground")
                sh("input", "swipe", str(start_x), "820", str(end_x), "820", "400")
    time.sleep(max(0, seconds - (time.monotonic() - begin)))
    end = ticks(process)
    elapsed = time.monotonic() - begin
    if pid() != process:
        raise SystemExit("Process changed during measurement")
    after = task_times(process) if profile else {}
    values = metrics(sh("dumpsys", "gfxinfo", PKG), sh("dumpsys", "meminfo", PKG))
    values["cpu_pct"] = round(100 * (end - start) / hz / elapsed, 2)
    if profile:
        values["threads"] = thread_delta(before, after)
    return values


def memory_cycles(count):
    """Exercise the Persian 720px Honor layout. Stop on any unexpected screen or active trip."""
    import json
    if sh("getprop", "ro.product.model").strip() != "ALT-LX2" or PKG != "ir.metromax.debug":
        raise SystemExit("Expected Honor passenger Debug")
    process = pid()
    component = sh("cmd", "package", "resolve-activity", "--brief", "-a", "android.intent.action.MAIN",
                   "-c", "android.intent.category.LAUNCHER", PKG).strip().splitlines()[-1]
    if not component.startswith(PKG + "/"):
        raise SystemExit("Launcher unavailable")

    def guard():
        if not top_is_app() or pid() != process or "TrackingService" in sh("dumpsys", "activity", "services", PKG):
            raise SystemExit("Lost idle foreground")

    def tap(x, y):
        guard()
        sh("input", "tap", str(x), str(y))
        time.sleep(.65)

    def screen():
        guard()
        return ui.adb("exec-out", "uiautomator", "dump", "/dev/tty")

    def require(label):
        if label not in screen():
            raise SystemExit("Expected " + label)

    def page(label):
        tap(673, 128)
        xml = screen()
        point = ui.find(label, "".join(node for node in xml.split("<node") if f'text="{label}"' in node))
        if not point:
            raise SystemExit("Missing menu item " + label)
        tap(*point)
        time.sleep(.8)

    def record(index):
        guard()
        row = metrics(sh("dumpsys", "gfxinfo", PKG), sh("dumpsys", "meminfo", PKG))
        print(json.dumps(dict(cycle=index, **row)), flush=True)

    require("لایه‌های نقشه")
    record(0)
    for index in range(1, count + 1):
        for x, y in [(662, 1296), (662, 1379)]:
            tap(x, y)
        for start, end in [(240, 460), (460, 240)]:
            guard()
            sh("input", "swipe", str(start), "820", str(end), "820", "400")
        for _ in range(2):
            tap(662, 1474)
            # The layer panel times out before a full accessibility dump can finish.
            tap(510, 992)
            tap(510, 1172)
            time.sleep(9)
        tap(650, 235)
        require("ایستگاه، محله")
        guard()
        sh("input", "text", "103")
        time.sleep(1)
        tap(650, 235)
        if "پاک کردن جست‌وجو" in screen():
            tap(650, 235)
        require("جستجوی ایستگاه")
        page("معرفی ایستگاه‌ها")
        require("جستجوی ایستگاه")
        page("سفر")
        require("ایستگاه مقصد")
        page("تنظیمات")
        page("نقشه زنده")
        require("لایه‌های نقشه")
        guard()
        sh("input", "keyevent", "HOME")
        time.sleep(2)
        sh("am", "start", "-W", "-n", component)
        time.sleep(3)
        if "LocationSettingsCheckerActivity" in sh("dumpsys", "window", "|", "grep", "mCurrentFocus"):
            sh("input", "keyevent", "BACK")
            time.sleep(1)
        require("لایه‌های نقشه")
        record(index)


def main():
    import argparse
    import json
    import os
    from statistics import median

    global PKG
    parser = argparse.ArgumentParser(description="Measure the current screen without starting a trip")
    parser.add_argument("--serial", required=True)
    parser.add_argument("--adb", default=os.environ.get("ADB", "adb"))
    parser.add_argument("--admin", action="store_true")
    parser.add_argument("--seconds", type=int, default=15)
    parser.add_argument("--runs", type=int, default=3)
    parser.add_argument("--scenario", required=True)
    parser.add_argument("--pan", action="store_true", help="Six swipes on an open 720px MetroMax map")
    parser.add_argument("--profile", action="store_true", help="Report surviving threads from schedstat")
    parser.add_argument("--legacy-emulator-trip", action="store_true")
    parser.add_argument("--trace", action="store_true", help="Summarize a short atrace without saving system data")
    parser.add_argument("--cycles", type=int, help="Idle Honor memory cycles, JSON lines")
    args = parser.parse_args()
    if args.seconds < 1 or args.runs < 1:
        parser.error("seconds and runs must be positive")
    ui.ADB = args.adb
    ui.env["ANDROID_SERIAL"] = args.serial
    if args.legacy_emulator_trip:
        if not args.serial.startswith("emulator-") or sh("getprop", "ro.kernel.qemu").strip() != "1":
            parser.error("Legacy trip requires an emulator")
        legacy_scenarios()
        return
    PKG = "ir.metromax.admin.debug" if args.admin else "ir.metromax.debug"
    if args.cycles:
        memory_cycles(args.cycles)
        return
    if args.trace:
        process = pid()
        tasks = task_times(process)
        trace = sh("atrace", "-t", str(args.seconds), "-b", "16384", "sched", "gfx", "view", "dalvik")
        if pid() != process:
            raise SystemExit("Process changed")
        print(json.dumps(trace_summary(trace, tasks)))
        return
    rows = [sample(args.seconds, args.pan, args.profile) for _ in range(args.runs)]
    summary = {}
    for key in rows[0]:
        if key == "threads":
            continue
        valid = [row[key] for row in rows if row[key] is not None]
        summary[key] = median(valid) if len(valid) == len(rows) else None
    print(json.dumps(dict(scenario=args.scenario, seconds=args.seconds, runs=rows, median=summary)))


if __name__ == "__main__":
    main()

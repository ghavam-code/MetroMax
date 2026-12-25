"""Repeatable live-map frame and memory measurements. No trip. No screenshots during timing."""
import os
import re
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import _device as d

PKG = sys.argv[1]
SCENARIO = sys.argv[2]
PHASE = sys.argv[3]  # before | after
KIND = sys.argv[4]  # pan | idle | pinch | slowpan
SECONDS = float(sys.argv[5]) if len(sys.argv) > 5 else 0.0
RUN = sys.argv[6] if len(sys.argv) > 6 else "1"

OUT_DIR = os.path.join(d.ROOT, "benchmarks", PHASE)
RAW_DIR = os.path.join(d.ROOT, "benchmarks", "raw")
os.makedirs(OUT_DIR, exist_ok=True)
os.makedirs(RAW_DIR, exist_ok=True)


def pid():
    text = d.sh("pidof", PKG).strip().split()
    return text[0] if text else ""


def ticks(p):
    s = d.sh("cat", f"/proc/{p}/stat")
    f = s[s.rindex(")") + 2:].split()
    return int(f[11]) + int(f[12])


def parse_mem(text):
    def grab(name):
        match = re.search(rf"{re.escape(name)}:\s+(\d+)", text)
        return int(match.group(1)) if match else -1

    rss = grab("TOTAL RSS")
    pss = grab("TOTAL PSS")
    return {
        "pss_kb": pss,
        "rss_kb": rss if rss >= 0 else grab("TOTAL RSS:"),
        "java_kb": grab("Java Heap"),
        "native_kb": grab("Native Heap"),
        "graphics_kb": grab("Graphics"),
        "code_kb": grab("Code"),
        "private_other_kb": grab("Private Other"),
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


def parse_framestats(text):
    rows = []
    for line in text.splitlines():
        parts = line.split(",")
        if len(parts) >= 17 and parts[0].strip().isdigit():
            try:
                intended = int(parts[1]) if parts[1].strip().lstrip("-").isdigit() else int(parts[2])
                # FrameTimeline: INTENDED_VSYNC is usually field 2 (index 1) in older dumps; keep both.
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
        i = min(len(rows) - 1, int(round((p / 100.0) * (len(rows) - 1))))
        return f"{rows[i]:.1f}"

    return {
        "fs_n": str(len(rows)),
        "fs_p50": pct(50),
        "fs_p90": pct(90),
        "fs_p95": pct(95),
        "fs_p99": pct(99),
        "fs_over_16": str(sum(1 for x in rows if x > 16.7)),
        "fs_over_32": str(sum(1 for x in rows if x > 32.0)),
    }


def pan():
    for _ in range(6):
        d.swipe(180, 980, 520, 1180, 320)
        d.swipe(520, 1180, 180, 980, 320)


def slowpan():
    for _ in range(4):
        d.swipe(200, 1000, 480, 1120, 900)
        d.swipe(480, 1120, 200, 1000, 900)


def pinch():
    # Two-finger zoom is not available from `input swipe`; use the zoom buttons twice each way.
    xml = d.dump()
    plus = d.find("+", xml, exact=True) or d.find("بزرگ", xml)
    minus = d.find("−", xml) or d.find("-", xml, exact=True) or d.find("کوچک", xml)
    if plus:
        d.tap(plus[0], plus[1], 0.4)
        d.tap(plus[0], plus[1], 0.4)
    if minus:
        d.tap(minus[0], minus[1], 0.4)
        d.tap(minus[0], minus[1], 0.4)


d.require_app()
p = pid()
if not p:
    raise SystemExit("no pid for " + PKG)

d.sh("dumpsys", "gfxinfo", PKG, "reset")
cpu0 = ticks(p)
t0 = time.time()
if KIND == "pan":
    pan()
elif KIND == "slowpan":
    slowpan()
elif KIND == "pinch":
    pinch()
elif KIND == "idle":
    time.sleep(SECONDS if SECONDS > 0 else 8.0)
else:
    raise SystemExit("unknown kind " + KIND)
elapsed = time.time() - t0
cpu1 = ticks(pid() or p)
gfx = d.sh("dumpsys", "gfxinfo", PKG)
fs = d.sh("dumpsys", "gfxinfo", PKG, "framestats")
mem = d.sh("dumpsys", "meminfo", PKG)
cpuinfo = d.sh("dumpsys", "cpuinfo")
g = parse_gfx(gfx)
m = parse_mem(mem)
fstat = parse_framestats(fs)
cpu_pct = 100.0 * (cpu1 - cpu0) / 100.0 / max(elapsed, 0.001)

lines = [
    f"pkg {PKG}",
    f"scenario {SCENARIO}",
    f"phase {PHASE}",
    f"kind {KIND}",
    f"run {RUN}",
    f"elapsed_s {elapsed:.2f}",
    f"cpu_pct {cpu_pct:.1f}",
    f"frames {g['frames']}",
    f"janky_n {g['janky_n']}",
    f"janky_pct {g['janky_pct']}",
    f"p50 {g['p50']}",
    f"p90 {g['p90']}",
    f"p95 {g['p95']}",
    f"p99 {g['p99']}",
    f"pss_kb {m['pss_kb']}",
    f"rss_kb {m['rss_kb']}",
    f"java_kb {m['java_kb']}",
    f"native_kb {m['native_kb']}",
    f"graphics_kb {m['graphics_kb']}",
    f"framestats_n {fstat['fs_n']}",
    f"framestats_p50_ms {fstat['fs_p50']}",
    f"framestats_p90_ms {fstat['fs_p90']}",
    f"framestats_p95_ms {fstat['fs_p95']}",
    f"framestats_p99_ms {fstat['fs_p99']}",
    f"framestats_over_16ms {fstat['fs_over_16']}",
    f"framestats_over_32ms {fstat['fs_over_32']}",
]
summary = "\n".join(lines) + "\n"
name = f"{SCENARIO}-run{RUN}.txt"
open(os.path.join(OUT_DIR, name), "w", encoding="utf-8").write(summary)
raw_name = f"{PHASE}-{SCENARIO}-run{RUN}"
open(os.path.join(RAW_DIR, raw_name + "-gfx.txt"), "w", encoding="utf-8").write(gfx)
open(os.path.join(RAW_DIR, raw_name + "-framestats.txt"), "w", encoding="utf-8").write(fs)
open(os.path.join(RAW_DIR, raw_name + "-mem.txt"), "w", encoding="utf-8").write(mem)
# cpuinfo can be large; keep the header and MetroMax lines only.
keep = []
for line in cpuinfo.splitlines():
    if "Load" in line or "CPU usage" in line or PKG in line or "TOTAL" in line:
        keep.append(line)
open(os.path.join(RAW_DIR, raw_name + "-cpu.txt"), "w", encoding="utf-8").write("\n".join(keep) + "\n")
print(summary)

"""Two-minute idle or pan on the live map. No screenshots."""
import os
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import _device as d

PKG = sys.argv[1]
SCENARIO = sys.argv[2]
PHASE = sys.argv[3]
KIND = sys.argv[4]
SECONDS = float(sys.argv[5])

# Reuse the bench parser by calling a local copy of the measurement window.
import subprocess
bench = os.path.join(os.path.dirname(os.path.abspath(__file__)), "_bench.py")
if KIND == "idle":
    subprocess.check_call(
        [sys.executable, bench, PKG, SCENARIO, PHASE, "idle", str(SECONDS), "1"],
        env=dict(os.environ, PYTHONIOENCODING="utf-8"),
    )
elif KIND == "pan":
    d.require_app()
    # _bench pan is a fixed 12 swipes. Repeat it for the requested duration.
    end = time.time() + SECONDS
    n = 0
    d.sh("dumpsys", "gfxinfo", PKG, "reset")
    t0 = time.time()
    while time.time() < end:
        d.swipe(180, 980, 520, 1180, 320)
        d.swipe(520, 1180, 180, 980, 320)
        n += 1
    elapsed = time.time() - t0
    gfx = d.sh("dumpsys", "gfxinfo", PKG)
    mem = d.sh("dumpsys", "meminfo", PKG)
    out = os.path.join(d.ROOT, "benchmarks", PHASE, SCENARIO + "-long.txt")
    open(out, "w", encoding="utf-8").write(
        f"elapsed_s {elapsed:.1f}\nswipes_pairs {n}\n\n" + gfx.split("HISTOGRAM")[0] + "\n" + mem
    )
    print(open(out, encoding="utf-8").read()[:1500])
else:
    raise SystemExit("idle|pan")

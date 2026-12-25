"""Warm up once, then repeat a bench scenario three times."""
import os
import subprocess
import sys
import time

ROOT = os.path.dirname(os.path.abspath(__file__))
PKG = sys.argv[1]
SCENARIO = sys.argv[2]
PHASE = sys.argv[3]
KIND = sys.argv[4]
SECONDS = sys.argv[5] if len(sys.argv) > 5 else "8"

bench = os.path.join(ROOT, "_bench.py")
env = dict(os.environ, PYTHONIOENCODING="utf-8")

print("WARMUP", SCENARIO)
subprocess.check_call([sys.executable, bench, PKG, SCENARIO + "-warmup", PHASE, KIND, SECONDS, "0"], env=env)
time.sleep(1.0)
for run in ("1", "2", "3"):
    print("RUN", SCENARIO, run)
    subprocess.check_call([sys.executable, bench, PKG, SCENARIO, PHASE, KIND, SECONDS, run], env=env)
    time.sleep(0.8)

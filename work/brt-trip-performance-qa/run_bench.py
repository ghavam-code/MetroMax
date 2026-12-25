# -*- coding: utf-8 -*-
"""Warm-up plus three measured runs. Serial stays inside bench.py."""
import subprocess
import sys

PKG, SCENARIO, PHASE, KIND = sys.argv[1:5]
SECONDS = sys.argv[5] if len(sys.argv) > 5 else "0"
HERE = r"D:\ALL_Code\26_Mobile_APP_Metro\work\brt-trip-performance-qa\bench.py"
for run in ("0", "1", "2", "3"):
    name = SCENARIO + ("-warmup" if run == "0" else "")
    args = ["python", HERE, PKG, name, PHASE, KIND, SECONDS, run]
    print("RUN", name, run, flush=True)
    result = subprocess.run(args)
    if result.returncode != 0:
        raise SystemExit(result.returncode)

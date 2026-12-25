# -*- coding: utf-8 -*-
"""Fit the network, set layers, close the panel, then bench. Serial stays local."""
import subprocess
import sys

HERE = r"D:\ALL_Code\26_Mobile_APP_Metro\work\brt-trip-performance-qa"
SCENARIO = sys.argv[1]
LAYERS = sys.argv[2:]
subprocess.check_call(["python", HERE + r"\phone_layers.py", "fit", SCENARIO + "-fit.png"], cwd=HERE)
subprocess.check_call(["python", HERE + r"\phone_layers.py", "set", *LAYERS], cwd=HERE)
subprocess.check_call(["python", HERE + r"\phone_layers.py", "close", SCENARIO + "-ready.png"], cwd=HERE)
subprocess.check_call(["python", HERE + r"\run_bench.py", "ir.metromax.debug", SCENARIO, "after", "pan"], cwd=HERE)

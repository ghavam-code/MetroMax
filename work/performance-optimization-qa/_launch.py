"""Bring a Debug edition to the front."""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import _device as d

pkg = sys.argv[1] if len(sys.argv) > 1 else "ir.metromax.debug"
d.launch(pkg)
print(d.top())

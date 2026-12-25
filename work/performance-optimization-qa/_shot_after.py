"""Screenshot the live map into screenshots/after."""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import _device as d

name = sys.argv[1] if len(sys.argv) > 1 else "after.png"
folder = sys.argv[2] if len(sys.argv) > 2 else "after"
d.shot(folder, name)

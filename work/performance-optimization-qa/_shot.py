"""Screenshot only when MetroMax is the top activity."""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import _device as d

folder = sys.argv[1]
name = sys.argv[2]
d.shot(folder, name)

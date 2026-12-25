"""Dump zoom-rail bounds on the live map. Screenshot only if MetroMax is top."""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import _device as d

label = sys.argv[1] if len(sys.argv) > 1 else "controls"
xml = d.dump()
rows = []
for text, x1, y1, x2, y2 in d.nodes(xml):
    if any(key in text for key in ("بزرگ", "کوچک", "Zoom", "لایه", "Map layers", "layers")):
        rows.append(f"{text}\t{x1},{y1}-{x2},{y2}\tcenter={(x1+x2)//2}")
out = os.path.join(d.ROOT, "benchmarks", "raw", label + "-bounds.txt")
os.makedirs(os.path.dirname(out), exist_ok=True)
open(out, "w", encoding="utf-8").write("\n".join(rows) + "\n")
print("\n".join(rows) if rows else "NO_CONTROLS")
print("W", 720)

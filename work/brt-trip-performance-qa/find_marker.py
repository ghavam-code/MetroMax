# -*- coding: utf-8 -*-
"""Find a pale station square near a crop origin. Local screenshot only."""
import os
import sys

from PIL import Image

ROOT = os.path.dirname(os.path.abspath(__file__))
SHOT = os.path.join(ROOT, "screenshots", "physical-device")


def main():
    name = sys.argv[1]
    x0, y0, x1, y1 = map(int, sys.argv[2:6])
    im = Image.open(os.path.join(SHOT, name)).convert("RGB")
    hits = []
    for y in range(y0, y1):
        for x in range(x0, x1):
            r, g, b = im.getpixel((x, y))
            if r > 210 and g > 210 and b > 210:
                hits.append((x, y))
    if not hits:
        print("NONE")
        return
    cx = sum(p[0] for p in hits) // len(hits)
    cy = sum(p[1] for p in hits) // len(hits)
    print("COUNT", len(hits), "CENTER", cx, cy, "BOX", min(p[0] for p in hits), min(p[1] for p in hits), max(p[0] for p in hits), max(p[1] for p in hits))


if __name__ == "__main__":
    main()

# -*- coding: utf-8 -*-
"""Crop a phone screenshot for visual layer checks. No serial."""
import sys
from PIL import Image

src, dest, x1, y1, x2, y2 = sys.argv[1], sys.argv[2], *map(int, sys.argv[3:7])
Image.open(src).crop((x1, y1, x2, y2)).save(dest)
print("CROP", dest)

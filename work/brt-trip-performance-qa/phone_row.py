# -*- coding: utf-8 -*-
import re
import sys

xml = open(sys.argv[1], encoding="utf-8").read()
needle = sys.argv[2]
for match in re.finditer(r"<node [^>]*>", xml):
    tag = match.group(0)
    text = re.search(r'text="([^"]*)"', tag)
    desc = re.search(r'content-desc="([^"]*)"', tag)
    bounds = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', tag)
    label = ((text.group(1) if text else "") or (desc.group(1) if desc else "")).strip()
    if bounds and needle in label:
        x1, y1, x2, y2 = map(int, bounds.groups())
        print(label, x1, y1, x2, y2, "center", (x1 + x2) // 2, (y1 + y2) // 2)

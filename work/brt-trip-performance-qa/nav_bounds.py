# -*- coding: utf-8 -*-
import re
import sys

xml = open(sys.argv[1], encoding="utf-8").read()
for match in re.finditer(r"<node [^>]*>", xml):
    tag = match.group(0)
    text = re.search(r'text="([^"]*)"', tag)
    desc = re.search(r'content-desc="([^"]*)"', tag)
    bounds = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', tag)
    click = 'clickable="true"' in tag
    label = ((text.group(1) if text else "") or (desc.group(1) if desc else "")).strip()
    if bounds and (click or label):
        x1, y1, x2, y2 = map(int, bounds.groups())
        if y1 > 1800 or label:
            print(f"{label!r} click={click} {x1},{y1}-{x2},{y2}")

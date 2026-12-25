# -*- coding: utf-8 -*-
"""Local crop and control bounds for phone map QA. Serial is not printed."""
import os
import re
import sys

from PIL import Image

ROOT = os.path.dirname(os.path.abspath(__file__))
SHOT = os.path.join(ROOT, "screenshots", "physical-device")


def bounds(xml_name):
    xml = open(os.path.join(SHOT, xml_name), encoding="utf-8").read()
    for match in re.finditer(r"<node [^>]*>", xml):
        tag = match.group(0)
        desc = re.search(r'content-desc="([^"]*)"', tag)
        box = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', tag)
        if desc and desc.group(1) and box:
            print(desc.group(1), box.group(1), box.group(2), box.group(3), box.group(4))


def crop(src, dest, x1, y1, x2, y2):
    Image.open(os.path.join(SHOT, src)).crop((x1, y1, x2, y2)).save(os.path.join(SHOT, dest))
    print("CROP", dest)


if __name__ == "__main__":
    cmd = sys.argv[1]
    if cmd == "bounds":
        bounds(sys.argv[2])
    elif cmd == "crop":
        crop(sys.argv[2], sys.argv[3], *map(int, sys.argv[4:8]))
    else:
        raise SystemExit("unknown")

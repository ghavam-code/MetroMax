# -*- coding: utf-8 -*-
import re
import sys

path = sys.argv[1]
text = open(path, encoding="utf-8").read()
labels = [m for m in re.findall(r'text="([^"]*)"', text) if m]
descs = [m for m in re.findall(r'content-desc="([^"]*)"', text) if m]
print("TEXTS", labels[:40])
print("DESCS", descs[:20])

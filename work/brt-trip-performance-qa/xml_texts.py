# -*- coding: utf-8 -*-
"""Print unique UI texts from a dump. No serial."""
import re
import sys

xml = open(sys.argv[1], encoding="utf-8").read()
seen = []
for match in re.finditer(r'(?:text|content-desc)="([^"]+)"', xml):
    text = match.group(1).strip()
    if text and text not in seen:
        seen.append(text)
print("\n".join(seen))
print("COUNT", len(seen))

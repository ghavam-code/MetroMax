# -*- coding: utf-8 -*-
import re
import sys

xml = open(sys.argv[1], encoding="utf-8").read()
for match in re.finditer(
    r'<node [^>]*checkable="true"[^>]*>.*?</node></node>',
    xml,
):
    block = match.group(0)
    checked = re.search(r'checked="([^"]*)"', block)
    text = re.search(r'text="([^"]+)"', block)
    if text:
        print(text.group(1), "checked=" + (checked.group(1) if checked else "?"))

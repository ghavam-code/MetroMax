"""Print visible texts from a uiautomator dump. Temporary, not for Git."""
import os
import sys

path = sys.argv[1]
xml = open(path, encoding="utf-8").read()
seen = []
import re
for text in re.findall(r'(?:text|content-desc)="([^"]*)"', xml):
    text = text.strip()
    if text and text not in seen:
        seen.append(text)
        print(text)

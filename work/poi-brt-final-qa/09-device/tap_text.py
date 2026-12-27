"""Tap the first node whose text or content-desc contains the query."""
import re
import subprocess
import sys
from pathlib import Path

ADB = r"D:\DevTools\Android\sdk\platform-tools\adb.exe"
SERIAL = "A9SSBB4B12109658"
query = sys.argv[1]
xml = Path(sys.argv[2])
text = xml.read_text(encoding="utf-8")
for m in re.finditer(r'<node [^>]*>', text):
    node = m.group(0)
    label = re.search(r'text="([^"]*)"', node)
    desc = re.search(r'content-desc="([^"]*)"', node)
    bounds = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', node)
    hay = ((label.group(1) if label else "") + " " + (desc.group(1) if desc else ""))
    if query in hay and bounds:
        x = (int(bounds.group(1)) + int(bounds.group(3))) // 2
        y = (int(bounds.group(2)) + int(bounds.group(4))) // 2
        subprocess.check_call([ADB, "-s", SERIAL, "shell", "input", "tap", str(x), str(y)])
        print("tapped", query, x, y)
        sys.exit(0)
print("not found", query)
sys.exit(1)

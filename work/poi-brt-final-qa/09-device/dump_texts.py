"""Print visible texts from a uiautomator dump."""
import re
import sys
from pathlib import Path

path = Path(sys.argv[1])
text = path.read_text(encoding="utf-8")
found = re.findall(r'text="([^"]*)"', text)
print("count", len([t for t in found if t]))
for item in found:
    if item:
        print(item)

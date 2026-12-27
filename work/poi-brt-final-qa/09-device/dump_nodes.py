"""Print clickable nodes with text or content description."""
import re
import sys
from pathlib import Path

text = Path(sys.argv[1]).read_text(encoding="utf-8")
for m in re.finditer(r'<node [^>]*>', text):
    node = m.group(0)
    label = re.search(r'text="([^"]*)"', node)
    desc = re.search(r'content-desc="([^"]*)"', node)
    bounds = re.search(r'bounds="([^"]*)"', node)
    click = 'clickable="true"' in node
    t = label.group(1) if label else ""
    d = desc.group(1) if desc else ""
    if click or t or d:
        print(("CLICK " if click else "      ") + (bounds.group(1) if bounds else "") + " | " + t + " | " + d)

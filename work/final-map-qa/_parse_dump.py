"""Print checkable rows from a uiautomator dump. Temporary helper, not for Git."""
import os
import re
import sys

path = sys.argv[1] if len(sys.argv) > 1 else os.path.join(os.environ["TEMP"], "emu-u.xml")
xml = open(path, encoding="utf-8").read()
for match in re.finditer(r"<node [^>]+>", xml):
    node = match.group(0)
    text = re.search(r'text="([^"]*)"', node)
    desc = re.search(r'content-desc="([^"]*)"', node)
    bounds = re.search(r'bounds="([^"]+)"', node)
    checked = re.search(r'checked="([^"]+)"', node)
    checkable = 'checkable="true"' in node
    clickable = 'clickable="true"' in node
    label = (text.group(1) if text else "") or (desc.group(1) if desc else "")
    if checkable or label:
        print(
            f"{label}\tchecked={checked.group(1) if checked else ''}\t"
            f"{bounds.group(1) if bounds else ''}\tclick={clickable}\tcheck={checkable}"
        )

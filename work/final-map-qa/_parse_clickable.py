"""Print clickable nodes from the last dump. Temporary, not for Git."""
import os
import re

path = os.path.join(os.environ["TEMP"], "u.xml")
text = open(path, encoding="utf-8").read()
for match in re.finditer(r"<node [^>]*>", text):
    node = match.group(0)
    clickable = re.search(r'clickable="([^"]*)"', node)
    if not clickable or clickable.group(1) != "true":
        continue
    desc = re.search(r'content-desc="([^"]*)"', node)
    label = re.search(r'text="([^"]*)"', node)
    bounds = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', node)
    cls = re.search(r'class="([^"]*)"', node)
    d = desc.group(1) if desc else ""
    t = label.group(1) if label else ""
    c = cls.group(1) if cls else ""
    print(f"class={c} text={t!r} desc={d!r} bounds={bounds.groups() if bounds else '?'}")

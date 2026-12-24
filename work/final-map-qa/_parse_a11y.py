"""Print non-empty accessibility nodes from the last dump. Temporary, not for Git."""
import os
import re

path = os.path.join(os.environ["TEMP"], "u.xml")
text = open(path, encoding="utf-8").read()
print("len", len(text))
for match in re.finditer(r"<node [^>]*>", text):
    node = match.group(0)
    desc = re.search(r'content-desc="([^"]*)"', node)
    label = re.search(r'text="([^"]*)"', node)
    bounds = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', node)
    clickable = re.search(r'clickable="([^"]*)"', node)
    d = desc.group(1) if desc else ""
    t = label.group(1) if label else ""
    if not d and not t:
        continue
    print(f"text={t!r} desc={d!r} click={clickable.group(1) if clickable else '?'} bounds={bounds.groups() if bounds else '?'}")

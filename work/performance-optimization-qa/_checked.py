"""Print checkable rows and their checked state from the current UI dump."""
import os
import re
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import _device as d

d.require_app()
xml = d.dump()
out = os.path.join(d.ROOT, "benchmarks", "raw", "layers-checked.txt")
rows = []
for match in re.finditer(r"<node [^>]*>", xml):
    tag = match.group(0)
    if 'checkable="true"' not in tag and 'checked="true"' not in tag:
        continue
    text = re.search(r'text="([^"]*)"', tag)
    desc = re.search(r'content-desc="([^"]*)"', tag)
    checked = re.search(r'checked="([^"]*)"', tag)
    bounds = re.search(r'bounds="([^"]*)"', tag)
    label = (text.group(1) if text else "") or (desc.group(1) if desc else "")
    rows.append(f"{label}\tchecked={checked.group(1) if checked else '?'}\t{bounds.group(1) if bounds else ''}")
# Also walk parents: Compose often puts checked on the row and text on a child.
# Fall back to nearby text by scanning sequential nodes.
nodes = list(re.finditer(r"<node [^>]*>", xml))
parsed = []
for match in nodes:
    tag = match.group(0)
    text = re.search(r'text="([^"]*)"', tag)
    desc = re.search(r'content-desc="([^"]*)"', tag)
    parsed.append({
        "text": (text.group(1) if text else "") or (desc.group(1) if desc else ""),
        "checkable": 'checkable="true"' in tag,
        "checked": 'checked="true"' in tag,
        "bounds": (re.search(r'bounds="([^"]*)"', tag) or type("x", (), {"group": lambda *_: ""})()).group(1),
    })
rows.append("-- sequential --")
for i, node in enumerate(parsed):
    if not node["checkable"]:
        continue
    label = node["text"]
    if not label:
        for nxt in parsed[i + 1:i + 6]:
            if nxt["text"]:
                label = nxt["text"]
                break
    rows.append(f"{label}\tchecked={node['checked']}\t{node['bounds']}")
open(out, "w", encoding="utf-8").write("\n".join(rows) + "\n")
print("\n".join(rows))

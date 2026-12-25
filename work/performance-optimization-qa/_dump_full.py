"""Dump every uiautomator node, including empty-text clickable ones."""
import os
import re
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import _device as d

d.require_app()
xml = d.dump()
out = os.path.join(d.ROOT, "benchmarks", "raw", "ui-full.xml")
open(out, "w", encoding="utf-8").write(xml)
print("bytes", len(xml), "nodes", xml.count("<node"))
for match in re.finditer(r"<node [^>]*>", xml):
    tag = match.group(0)
    text = re.search(r'text="([^"]*)"', tag)
    desc = re.search(r'content-desc="([^"]*)"', tag)
    bounds = re.search(r'bounds="([^"]*)"', tag)
    click = re.search(r'clickable="([^"]*)"', tag)
    t = (text.group(1) if text else "")
    c = (desc.group(1) if desc else "")
    if t or c or (click and click.group(1) == "true"):
        print((t or c or "[click]") + "\t" + (bounds.group(1) if bounds else "") + "\tclick=" + (click.group(1) if click else ""))
print("WROTE", out)

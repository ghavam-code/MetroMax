"""Show every MetroMax-like launcher node. Temporary."""
import re
import sys

xml = open(sys.argv[1], encoding="utf-8").read()
for match in re.finditer(r'<node [^>]*(?:MetroMax|مترومکس)[^>]*>', xml):
    node = match.group(0)
    text = re.search(r'text="([^"]*)"', node)
    desc = re.search(r'content-desc="([^"]*)"', node)
    bounds = re.search(r'bounds="([^"]*)"', node)
    pkg = re.search(r'package="([^"]*)"', node)
    print((text.group(1) if text else ""), "|", (desc.group(1) if desc else ""), "|", (bounds.group(1) if bounds else ""), "|", (pkg.group(1) if pkg else ""))

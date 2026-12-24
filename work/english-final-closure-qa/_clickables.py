"""Print clickable nodes. Temporary."""
import re
import sys

sys.path.insert(0, r"D:\ALL_Code\26_Mobile_APP_Metro\work\english-final-closure-qa")
import _qa as q

xml = q.dump()
for match in re.finditer(r'<node [^>]*clickable="true"[^>]*>', xml):
    node = match.group(0)
    text = re.search(r'text="([^"]*)"', node)
    desc = re.search(r'content-desc="([^"]*)"', node)
    bounds = re.search(r'bounds="([^"]*)"', node)
    print((text.group(1) if text else ""), "|", (desc.group(1) if desc else ""), "|", (bounds.group(1) if bounds else ""))

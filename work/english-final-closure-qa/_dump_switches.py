"""Print switch/checked state of layer rows. MetroMax must be top."""
import re
import sys

sys.path.insert(0, r"D:\ALL_Code\26_Mobile_APP_Metro\work\english-final-closure-qa")
import _qa as q

xml = q.dump()
for match in re.finditer(r"<node [^>]*>", xml):
    node = match.group(0)
    text = re.search(r'text="([^"]*)"', node)
    desc = re.search(r'content-desc="([^"]*)"', node)
    checked = re.search(r'checked="([^"]*)"', node)
    checkable = re.search(r'checkable="([^"]*)"', node)
    bounds = re.search(r'bounds="([^"]*)"', node)
    label = (text.group(1) if text else "") or (desc.group(1) if desc else "")
    if not label and (not checkable or checkable.group(1) != "true"):
        continue
    if label or (checkable and checkable.group(1) == "true"):
        print(
            f"{label}\tchecked={checked.group(1) if checked else '-'}"
            f"\tcheckable={checkable.group(1) if checkable else '-'}"
            f"\t{bounds.group(1) if bounds else ''}"
        )

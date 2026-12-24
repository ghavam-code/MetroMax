"""Change destination by tapping the current dest value. Temporary, not for Git."""
import sys
import time

sys.path.insert(0, r"D:\ALL_Code\26_Mobile_APP_Metro\work\final-map-qa")
from _phone_qa import adb, dump, tap, require_app, find, shot

query = sys.argv[1]
pick = sys.argv[2]
xml = dump()
hit = find("Destination station", xml)
if not hit:
    raise SystemExit("MISS dest")
tap(hit[0], hit[1] + 40, 0.9)
xml = dump()
search = find("Search stations", xml)
if search:
    tap(search[0], search[1], 0.4)
require_app()
# clear leftover query
adb("shell", "input", "keyevent", "123")  # move end
for _ in range(24):
    adb("shell", "input", "keyevent", "67")  # DEL
adb("shell", "input", "text", query.replace(" ", "%s"))
time.sleep(0.9)
xml = dump()
# Prefer a result whose bounds start below the search field.
chosen = None
from _phone_qa import nodes
for text, x1, y1, x2, y2 in nodes(xml):
    if pick.lower() in text.lower() and y1 > 500:
        chosen = ((x1 + x2) // 2, (y1 + y2) // 2, text)
        break
if not chosen:
    raise SystemExit("MISS " + pick)
tap(chosen[0], chosen[1], 1.2)
if len(sys.argv) > 3:
    shot(sys.argv[3])
print("DEST", chosen[2])

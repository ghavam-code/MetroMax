"""Open destination picker, search, pick. Temporary, not for Git. Never starts a trip."""
import sys
import time

sys.path.insert(0, r"D:\ALL_Code\26_Mobile_APP_Metro\work\final-map-qa")
from _phone_qa import adb, dump, tap, require_app, find, shot

query = sys.argv[1]
pick = sys.argv[2] if len(sys.argv) > 2 else query
xml = dump()
hit = find("Choose", xml, exact=True) or find("انتخاب", xml, exact=True) or find("Destination station", xml)
if not hit:
    raise SystemExit("MISS dest field")
tap(hit[0], hit[1], 0.9)
xml = dump()
search = find("Search stations", xml) or find("جستجوی ایستگاه", xml)
if search:
    tap(search[0], search[1], 0.4)
require_app()
adb("shell", "input", "text", query.replace(" ", "%s"))
time.sleep(0.9)
xml = dump()
hit = find(pick, xml)
if not hit:
    raise SystemExit("MISS " + pick)
tap(hit[0], hit[1], 1.2)
if len(sys.argv) > 3:
    shot(sys.argv[3])
print("DEST", pick)

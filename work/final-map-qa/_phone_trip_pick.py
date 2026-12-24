"""Pick origin or destination on the trip page. Temporary, not for Git. Never starts a trip."""
import sys
import time

sys.path.insert(0, r"D:\ALL_Code\26_Mobile_APP_Metro\work\final-map-qa")
from _phone_qa import adb, dump, tap, require_app, find

which = sys.argv[1]  # origin|dest
query = sys.argv[2]
pick = sys.argv[3] if len(sys.argv) > 3 else query
xml = dump()
if which == "origin":
    hit = find("Detect automatically", xml) or find("Origin station", xml) or find("تشخیص خودکار", xml)
    if not hit:
        # already chosen origin: tap the origin value area
        tap(280, 528, 0.8)
    else:
        tap(hit[0], hit[1], 0.8)
else:
    hit = find("Choose", xml, exact=True) or find("Destination station", xml) or find("انتخاب", xml)
    if not hit:
        tap(280, 750, 0.8)
    else:
        tap(hit[0], hit[1], 0.8)
time.sleep(0.4)
require_app()
adb("shell", "input", "text", query.replace(" ", "%s"))
time.sleep(0.9)
xml = dump()
hit = find(pick, xml)
if not hit:
    raise SystemExit("MISS " + pick)
tap(hit[0], hit[1], 1.1)
print("PICKED", which, pick)

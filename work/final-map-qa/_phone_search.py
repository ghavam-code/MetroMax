"""Open live-map search and type an ASCII query. Temporary, not for Git."""
import sys
import time

sys.path.insert(0, r"D:\ALL_Code\26_Mobile_APP_Metro\work\final-map-qa")
from _phone_qa import adb, dump, tap, shot, require_app

query = sys.argv[1]
pick = sys.argv[2] if len(sys.argv) > 2 else query
xml = dump()
rtl = "مترومکس" in xml
tap(500 if rtl else 280, 236, 0.7)
require_app()
adb("shell", "input", "text", query.replace(" ", "%s"))
time.sleep(0.8)
xml = dump()
# tap first result containing pick
from _phone_qa import find
hit = find(pick, xml)
if not hit:
    raise SystemExit("MISS " + pick)
tap(hit[0], hit[1], 1.2)
if len(sys.argv) > 3:
    shot(sys.argv[3])

"""Open the app menu. Temporary, not for Git."""
import sys

sys.path.insert(0, r"D:\ALL_Code\26_Mobile_APP_Metro\work\final-map-qa")
from _phone_qa import dump, tap, shot

xml = dump()
rtl = "مترومکس" in xml
tap(672 if rtl else 48, 129, 0.7)
if len(sys.argv) > 1:
    shot(sys.argv[1])

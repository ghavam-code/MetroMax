"""Switch theme from the menu while the map section stays selected. Temporary, not for Git."""
import sys

sys.path.insert(0, r"D:\ALL_Code\26_Mobile_APP_Metro\work\final-map-qa")
from _phone_qa import dump, tap, shot

mode = sys.argv[1]  # light|dark
shot_name = sys.argv[2]
xml = dump()
rtl = "مترومکس" in xml
tap(672 if rtl else 48, 129, 0.7)
if mode == "light":
    tap(600 if rtl else 120, 1441, 0.9)
else:
    tap(228 if rtl else 492, 1441, 0.9)
tap(557 if rtl else 163, 466, 1.0)
shot(shot_name)

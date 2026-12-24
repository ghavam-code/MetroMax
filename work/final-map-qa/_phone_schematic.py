"""Open layers, tap the city/schematic switch, capture. Temporary, not for Git."""
import sys

sys.path.insert(0, r"D:\ALL_Code\26_Mobile_APP_Metro\work\final-map-qa")
from _phone_qa import tap, shot

name = sys.argv[1] if len(sys.argv) > 1 else "schematic-toggle.png"
tap(662, 1474, 0.65)
tap(355, 1174, 1.6)
shot(name)
if len(sys.argv) > 2:
    tap(200, 700, 0.4)
    shot(sys.argv[2])

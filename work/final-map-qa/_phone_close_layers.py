"""Close the layers panel if open, then capture. Temporary, not for Git."""
import sys

sys.path.insert(0, r"D:\ALL_Code\26_Mobile_APP_Metro\work\final-map-qa")
from _phone_qa import dump, tap, shot

xml = dump()
if "بستن" in xml or "Close" in xml or "map_close" in xml:
    tap(662, 1474, 0.5)
shot(sys.argv[1] if len(sys.argv) > 1 else "layers-closed.png")

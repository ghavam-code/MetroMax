"""Pixel share vs golden, same rule as MapVisualTest: channel delta > 8."""
from PIL import Image
import os

GOLDEN = r"D:\ALL_Code\26_Mobile_APP_Metro\android\app\src\androidTest\assets\golden"
ACTUAL = r"D:\ALL_Code\26_Mobile_APP_Metro\work\english-final-closure-qa\mapvisual-user\mapvisual"
NAMES = [
    "geographic_opening",
    "geographic_focus_interchange",
    "schematic_opening",
    "geographic_way_and_destination",
]
TOL = 8
LIMIT = 0.002

for name in NAMES:
    g = Image.open(os.path.join(GOLDEN, name + ".png")).convert("RGB")
    a = Image.open(os.path.join(ACTUAL, name + ".png")).convert("RGB")
    if g.size != a.size:
        print(name, "SIZE", a.size, g.size)
        continue
    gp = list(g.getdata())
    ap = list(a.getdata())
    bad = 0
    for (ar, ag, ab), (gr, gg, gb) in zip(ap, gp):
        if abs(ar - gr) > TOL or abs(ag - gg) > TOL or abs(ab - gb) > TOL:
            bad += 1
    share = bad / len(ap)
    print(f"{name}: {share * 100:.3f}%  {'FAIL' if share > LIMIT else 'PASS'}")

"""Find a bright label blob on a map screenshot. Prints candidate tap points."""
from PIL import Image
import sys

im = Image.open(sys.argv[1]).convert("RGB")
w, h = im.size
# Station names are light pixels on the dark map, below the search bar and above the zoom buttons.
hits = []
for y in range(280, 1200, 2):
    for x in range(200, 700, 2):
        r, g, b = im.getpixel((x, y))
        if r > 200 and g > 200 and b > 200:
            hits.append((x, y))
print("bright", len(hits), "size", w, h)
if hits:
    xs = [p[0] for p in hits]
    ys = [p[1] for p in hits]
    print("bbox", min(xs), min(ys), max(xs), max(ys))

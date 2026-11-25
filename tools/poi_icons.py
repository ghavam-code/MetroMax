"""The guide's category icons (res/drawable-nodpi/poi_<key>.webp): Microsoft Fluent Emoji 3D (MIT licence), 160 px WebP,
the same as the first ones. Run once per new category:

  python tools/poi_icons.py [key ...]        (default: every key below that has no file yet)
"""

import io
import sys
import urllib.parse
import urllib.request
from pathlib import Path

from PIL import Image

RES = Path(__file__).resolve().parents[1] / "android/app/src/main/res/drawable-nodpi"
SIZE = 160
# category key -> Fluent emoji folder
EMOJI = {
    "hospital": "Hospital",
    "office": "Office building",
    "school": "School",
    "sport": "Stadium",
    "social": "People hugging",
    "embassy": "Globe with meridians",
    "public": "Post office",
    "court": "Balance scale",
    "bank": "Bank",
    "media": "Television",
    "hotel": "Hotel",
}


def fetch(key: str) -> Path:
    folder = EMOJI[key]
    path = f"assets/{folder}/3D/{folder.lower().replace(' ', '_')}_3d.png"
    url = "https://raw.githubusercontent.com/microsoft/fluentui-emoji/main/" + urllib.parse.quote(path)
    img = Image.open(io.BytesIO(urllib.request.urlopen(url, timeout=60).read())).convert("RGBA")
    img = img.resize((SIZE, SIZE), Image.LANCZOS)
    out = RES / f"poi_{key}.webp"
    img.save(out, "WEBP", quality=88, method=6)
    return out


if __name__ == "__main__":
    keys = sys.argv[1:] or [k for k in EMOJI if not (RES / f"poi_{k}.webp").exists()]
    for k in keys:
        print(k, fetch(k).stat().st_size, "bytes")

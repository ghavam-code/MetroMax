"""Measure APK sizes and zip entry groups. Does not install anything."""
import os
import sys
import zipfile
from collections import defaultdict

ROOT = r"D:\ALL_Code\26_Mobile_APP_Metro"
OUT = os.path.join(ROOT, "work", "performance-optimization-qa", "benchmarks", sys.argv[1] if len(sys.argv) > 1 else "before", "apk-size.txt")
APKS = [
    os.path.join(ROOT, r"android\app\build\outputs\apk\user\debug\app-user-debug.apk"),
    os.path.join(ROOT, r"android\app\build\outputs\apk\admin\debug\app-admin-debug.apk"),
    os.path.join(ROOT, r"android\app\build\outputs\apk\user\release\app-user-release-unsigned.apk"),
    os.path.join(ROOT, r"android\app\build\outputs\apk\admin\release\app-admin-release-unsigned.apk"),
]


def group(name):
    lower = name.lower()
    if lower.endswith(".dex"):
        return "dex"
    if lower.startswith("lib/"):
        return "native"
    if lower.startswith("assets/"):
        if "metro.db" in lower or lower.endswith(".db"):
            return "assets-db"
        if "basemap" in lower or "roads" in lower or lower.endswith(".pbf"):
            return "assets-map"
        if "guide" in lower:
            return "assets-guide"
        return "assets-other"
    if lower.startswith("res/font") or lower.endswith(".ttf") or lower.endswith(".otf"):
        return "fonts"
    if lower.endswith((".png", ".webp", ".jpg", ".jpeg")):
        return "images"
    if lower.endswith((".ogg", ".mp3", ".wav")):
        return "audio"
    if lower.startswith("res/"):
        return "resources"
    return "other"


lines = []
for path in APKS:
    lines.append("== " + os.path.basename(path) + " ==")
    if not os.path.isfile(path):
        lines.append("MISSING")
        lines.append("")
        continue
    size = os.path.getsize(path)
    lines.append(f"bytes {size}")
    lines.append(f"mb {size / (1024 * 1024):.2f}")
    buckets = defaultdict(lambda: [0, 0])
    with zipfile.ZipFile(path) as zf:
        for info in zf.infolist():
            g = group(info.filename)
            buckets[g][0] += info.compress_size
            buckets[g][1] += 1
    for key in sorted(buckets, key=lambda k: -buckets[k][0]):
        compressed, count = buckets[key]
        lines.append(f"{key:16s} {compressed:10d}  files {count}")
    lines.append("")

os.makedirs(os.path.dirname(OUT), exist_ok=True)
text = "\n".join(lines)
open(OUT, "w", encoding="utf-8").write(text)
print(text)

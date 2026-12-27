"""Compare APK packaging costs without extracting contents or reporting media files."""
import argparse
from collections import Counter
import json
from pathlib import Path
from zipfile import ZipFile


def category(name):
    ext = Path(name).suffix.lower()
    if name.startswith("assets/voice/") or ext in {".mp3", ".ogg", ".wav", ".m4a", ".aac"}:
        return None
    if name.startswith("lib/"):
        return "native/" + name.split("/")[1]
    if name.startswith("assets/map/"):
        return "map"
    if ext in {".webp", ".png", ".jpg", ".jpeg"}:
        return "images"
    if ext in {".ttf", ".otf"}:
        return "fonts"
    if ext in {".db", ".sqlite"}:
        return "sqlite"
    if ext in {".dex", ".json"}:
        return ext[1:]
    if name.startswith("assets/"):
        return "assets"
    if name.startswith("res/") or ext == ".arsc":
        return "resources"
    return "metadata"


def measure(path):
    packed, raw = Counter(), Counter()
    with ZipFile(path) as apk:
        for entry in apk.infolist():
            group = category(entry.filename)
            if group:
                packed[group] += entry.compress_size
                raw[group] += entry.file_size
    return dict(bytes=path.stat().st_size, packed=packed, raw=raw)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path)
    parser.add_argument("--before", type=Path)
    args = parser.parse_args()
    result = measure(args.apk)
    if args.before:
        old = measure(args.before)
        result["delta_bytes"] = result["bytes"] - old["bytes"]
        for field in ("packed", "raw"):
            delta = result[field].copy()
            delta.subtract(old[field])
            result["delta_" + field] = delta
    print(json.dumps(result, sort_keys=True))


if __name__ == "__main__":
    main()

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


def lossless_scenes(apk_path, output):
    """Compare equivalent WebP streams with actual AAPT output. Never change the source tree."""
    import hashlib
    import io
    from PIL import Image

    def pixels(image):
        return image.size, hashlib.sha256(image.convert("RGBA").tobytes()).digest()

    packed = {}
    with ZipFile(apk_path) as apk:
        for entry in apk.infolist():
            if entry.filename.startswith("res/") and entry.filename.endswith(".png") and entry.file_size > 100_000:
                with Image.open(io.BytesIO(apk.read(entry))) as image:
                    packed[pixels(image)] = entry.compress_size
    output.mkdir(parents=True, exist_ok=False)
    folder = Path(__file__).resolve().parents[1] / "android/app/src/main/res/drawable-nodpi"
    savings = {}
    for path in folder.glob("scene_*.png"):
        with Image.open(path) as image:
            key = pixels(image)
            if key not in packed or image.info.get("icc_profile"):
                continue
            data = io.BytesIO()
            image.save(data, format="WEBP", lossless=True, exact=True, method=6)
            if pixels(Image.open(data)) != key:
                raise ValueError("Pixel mismatch")
            saved = packed[key] - len(data.getvalue())
            if saved > 0:
                (output / path.with_suffix(".webp").name).write_bytes(data.getvalue())
                savings[path.stem] = saved
    return savings


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path)
    parser.add_argument("--before", type=Path)
    parser.add_argument("--lossless-scenes", type=Path, help="Stage smaller pixel-identical tour assets in a new folder")
    args = parser.parse_args()
    result = measure(args.apk)
    if args.lossless_scenes:
        result["scene_savings"] = lossless_scenes(args.apk, args.lossless_scenes)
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

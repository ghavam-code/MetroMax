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


def public_audit(path, mapping):
    """Report packaged reference paths and retained Admin entry points without dumping user data."""
    import re
    with ZipFile(path) as apk:
        forbidden = [entry for entry in apk.namelist() if entry.startswith(
            ("assets/database/", "assets/map/", "assets/guide/", "assets/station_search_aliases.csv")
        )]
        markers = (b"phone_uploads", b"upload-collected-data", b"RecordingProvider",
                   b"ir/metromax/ui/survey/", b"ir/metromax/online/UploadWorker;")
        hits = set()
        for name in apk.namelist():
            if re.fullmatch(r"classes\d*\.dex", name):
                data = apk.read(name)
                hits.update(marker.decode() for marker in markers if marker in data)
        manifest = apk.read("AndroidManifest.xml")
        recording_provider = any(".recordings".encode(codec) in manifest for codec in ("utf-8", "utf-16le"))
    retained = set()
    pattern = re.compile(r"^ir\.metromax\.(?:ui\.(?:survey|admin)\.|online\.(?:UploadWorker|AdminOnlineClient)|data\.journal\.RecordingProvider)")
    with mapping.open(encoding="utf-8") as lines:
        for line in lines:
            if pattern.match(line) and " -> " in line:
                retained.add(line.split(" -> ")[0].split("$")[0])
    return dict(reference_paths=sorted(forbidden), dex_markers=sorted(hits),
                recording_provider=recording_provider, mapping_classes=sorted(retained))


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
    parser.add_argument("--user-mapping", type=Path, help="Audit User Release with the matching R8 mapping")
    parser.add_argument("--lossless-scenes", type=Path, help="Stage smaller pixel-identical tour assets in a new folder")
    args = parser.parse_args()
    result = measure(args.apk)
    if args.user_mapping:
        result["public_audit"] = public_audit(args.apk, args.user_mapping)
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

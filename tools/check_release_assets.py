"""Fail if an offline base file is included in a release APK, even under a different name."""
import argparse
import hashlib
from pathlib import Path
from zipfile import ZipFile


def check(path):
    source = Path(__file__).resolve().parents[1] / "android/app/src/main/assets"
    files = [source / "station_search_aliases.csv"]
    for folder in ("database", "map", "guide"):
        files.extend(p for p in (source / folder).rglob("*") if p.is_file())
    known = {hashlib.sha256(p.read_bytes()).digest() for p in files}
    sizes = {p.stat().st_size for p in files}
    with ZipFile(path) as apk:
        if "AndroidManifest.xml" not in apk.namelist():
            raise ValueError("Missing APK manifest")
        for entry in apk.infolist():
            name = entry.filename
            if name.startswith(("assets/database/", "assets/guide/", "assets/map/")) or name == "assets/station_search_aliases.csv":
                raise ValueError("Bundled reference: " + name)
            if entry.file_size in sizes and hashlib.sha256(apk.read(entry)).digest() in known:
                raise ValueError("Unprotected copy: " + name)
    print(path.name, path.stat().st_size, "bytes; no base reference assets")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path, nargs="+")
    for apk in parser.parse_args().apk:
        check(apk)

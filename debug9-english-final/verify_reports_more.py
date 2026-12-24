"""More recounts for the debug9 reports."""
from __future__ import annotations

import csv
import zipfile
from collections import Counter
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
HERE = Path(__file__).resolve().parent


def main() -> None:
    for name in (
        "station-english-audit.csv",
        "attraction-english-audit.csv",
        "facility-english-audit.csv",
        "story-english-audit.csv",
    ):
        path = HERE / "statistics" / name
        with path.open(encoding="utf-8-sig", newline="") as handle:
            rows = list(csv.DictReader(handle))
        print(name, Counter(row["classification"] for row in rows))

    apk = ROOT / "dist/MetroMax-Debug-1.1.157.apk"
    old = ROOT / "dist/MetroMax-Debug-1.1.156.apk"
    for label, path in (("old", old), ("new", apk)):
        native = maps = guide = 0
        native_n = 0
        with zipfile.ZipFile(path) as zf:
            for info in zf.infolist():
                if info.filename.startswith("lib/"):
                    native += info.compress_size
                    native_n += 1
                if info.filename.endswith(".bin") and "/map/" in info.filename.replace("\\", "/"):
                    maps += info.compress_size
                    print(label, info.filename, info.compress_size, info.file_size)
                if "assets/map/" in info.filename:
                    maps += info.compress_size
                if "attractions.json" in info.filename or "stories.json" in info.filename:
                    guide += info.compress_size
                    print(label, info.filename, info.compress_size)
        print(label, "native_compress", native, "native_files", native_n, "guide_compress", guide)

    print("--- native breakdown new ---")
    with zipfile.ZipFile(apk) as zf:
        for info in zf.infolist():
            if info.filename.startswith("lib/") or info.filename.endswith("station_search_aliases.csv"):
                print(info.filename, info.compress_size, info.file_size)


if __name__ == "__main__":
    main()

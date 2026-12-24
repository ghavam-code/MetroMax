"""Compare packed asset sizes at debug6/7/8 tags and the working tree. Does not rebuild APKs."""
from __future__ import annotations

import subprocess
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
TAGS = {
    "debug6": "4df237d",
    "debug7": "544a720",
    "debug8": "aba969a",
}
PATHS = [
    "android/app/src/main/assets/database/metro.db",
    "android/app/src/main/assets/database/debug-reference.db",
    "android/app/src/main/assets/map/tehran.bin",
    "android/app/src/main/assets/map/mashhad.bin",
    "android/app/src/main/assets/map/isfahan.bin",
    "android/app/src/main/assets/map/shiraz.bin",
    "android/app/src/main/assets/map/tabriz.bin",
    "android/app/src/main/assets/guide/attractions.json",
    "android/app/src/main/assets/guide/stories.json",
    "android/app/src/main/assets/station_search_aliases.csv",
]


def git_size(rev: str, path: str) -> int | None:
    try:
        out = subprocess.check_output(
            ["git", "cat-file", "-s", f"{rev}:{path}"],
            cwd=ROOT,
            stderr=subprocess.DEVNULL,
            text=True,
        )
        return int(out.strip())
    except subprocess.CalledProcessError:
        return None


def main() -> None:
    print("path," + ",".join(TAGS) + ",working")
    for path in PATHS:
        sizes = [git_size(rev, path) for rev in TAGS.values()]
        working = (ROOT / path).stat().st_size if (ROOT / path).is_file() else None
        cells = ["" if s is None else str(s) for s in sizes] + ["" if working is None else str(working)]
        print(path + "," + ",".join(cells))


if __name__ == "__main__":
    main()

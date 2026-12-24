"""Recount evidence used by the debug9 reports. Read-only except this file's stdout."""
from __future__ import annotations

import csv
import hashlib
import xml.etree.ElementTree as ET
import zipfile
from collections import Counter
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parents[2]
HERE = Path(__file__).resolve().parent
GOLDEN = ROOT / "android/app/src/androidTest/assets/golden"
CASES = (
    "geographic_opening",
    "geographic_focus_interchange",
    "schematic_opening",
    "geographic_way_and_destination",
)


def compare(actual_path: Path, golden_path: Path) -> tuple[float, int, int]:
    actual = Image.open(actual_path).convert("RGBA")
    golden = Image.open(golden_path).convert("RGBA")
    if actual.size != golden.size:
        return 1.0, -1, -1
    a = list(actual.getdata())
    g = list(golden.getdata())
    different = 0
    for left, right in zip(a, g):
        if any(abs(left[i] - right[i]) > 8 for i in range(3)):
            different += 1
    return different / len(a), different, len(a)


def junit_totals(folder: Path) -> tuple[int, int, int]:
    tests = failures = errors = 0
    for path in folder.glob("TEST-*.xml"):
        root = ET.parse(path).getroot()
        tests += int(root.attrib.get("tests", 0))
        failures += int(root.attrib.get("failures", 0))
        errors += int(root.attrib.get("errors", 0))
    return tests, failures, errors


def lint_counts(path: Path) -> Counter:
    counts = Counter()
    for issue in ET.parse(path).getroot():
        counts[issue.attrib.get("severity", "?")] += 1
    return counts


def apk_zip(path: Path) -> tuple[int, int, int]:
    compress = 0
    names = 0
    with zipfile.ZipFile(path) as zf:
        for info in zf.infolist():
            compress += info.compress_size
            names += 1
    return path.stat().st_size, compress, names


def main() -> None:
    print("=== map visual vs golden ===")
    for folder_name in ("mapvisual-fa-final/mapvisual", "mapvisual/mapvisual"):
        folder = HERE / folder_name
        print(folder_name)
        for name in CASES:
            actual = folder / f"{name}.png"
            if not actual.is_file():
                print(" ", name, "MISSING")
                continue
            share, different, total = compare(actual, GOLDEN / f"{name}.png")
            diff = folder / f"{name}_diff.png"
            print(
                f"  {name}: {share * 100:.3f}% differ {different}/{total} "
                f"diff_file={diff.is_file()} pass={share <= 0.002}"
            )

    print("=== junit ===")
    for edition, rel in (
        ("user", "android/app/build/test-results/testUserDebugUnitTest"),
        ("admin", "android/app/build/test-results/testAdminDebugUnitTest"),
    ):
        tests, failures, errors = junit_totals(ROOT / rel)
        print(edition, "tests", tests, "failures", failures, "errors", errors)

    print("=== lint ===")
    for edition in ("userDebug", "adminDebug"):
        path = ROOT / f"android/app/build/reports/lint-results-{edition}.xml"
        print(edition, dict(lint_counts(path)))

    print("=== apk ===")
    for name in (
        "dist/MetroMax-Debug-1.1.156.apk",
        "dist/MetroMax-Admin-Debug-1.1.156.apk",
        "dist/MetroMax-Debug-1.1.157.apk",
        "dist/MetroMax-Admin-Debug-1.1.157.apk",
        "android/app/build/outputs/apk/user/debug/app-user-debug.apk",
        "android/app/build/outputs/apk/admin/debug/app-admin-debug.apk",
    ):
        path = ROOT / name
        if path.is_file():
            size, compress, names = apk_zip(path)
            print(name, "size", size, "compress", compress, "files", names)
        else:
            print(name, "MISSING")

    print("=== assets ===")
    for rel in (
        "android/app/src/main/assets/database/metro.db",
        "android/app/src/main/assets/map/tehran.bin",
        "android/app/src/main/assets/map/mashhad.bin",
        "android/app/src/main/assets/map/isfahan.bin",
        "android/app/src/main/assets/map/shiraz.bin",
        "android/app/src/main/assets/map/tabriz.bin",
        "android/app/src/main/assets/guide/attractions.json",
        "android/app/src/main/assets/guide/stories.json",
        "android/app/src/main/assets/station_search_aliases.csv",
    ):
        path = ROOT / rel
        print(rel, path.stat().st_size if path.is_file() else "MISSING")

    digest = hashlib.sha256(
        (ROOT / "android/app/src/main/assets/database/metro.db").read_bytes()
    ).hexdigest()
    print("metro.db sha256", digest)

    print("=== audits ===")
    for name in (
        "station-english-audit.csv",
        "attraction-english-audit.csv",
        "facility-english-audit.csv",
        "story-english-audit.csv",
    ):
        path = HERE / "statistics" / name
        with path.open(encoding="utf-8-sig", newline="") as handle:
            rows = list(csv.DictReader(handle))
        print(name, "rows", len(rows), "cols", list(rows[0]) if rows else [])
        if rows:
            for key in rows[0]:
                if any(token in key.lower() for token in ("review", "status", "flag", "problem")):
                    print(" ", key, Counter(row.get(key, "") for row in rows).most_common(8))

    place = ROOT / "data/seed/map_place_english.csv"
    with place.open(encoding="utf-8-sig", newline="") as handle:
        rows = list(csv.DictReader(handle))
    print("map_place_english rows", len(rows), "cols", list(rows[0]) if rows else [])
    if rows:
        for key in rows[0]:
            if "source" in key.lower():
                print(" ", key, Counter(row.get(key, "") for row in rows).most_common())
        empty_en = sum(1 for row in rows if not (row.get("name_en") or row.get("english") or "").strip())
        print(" empty english", empty_en)

    aliases = list(csv.DictReader((ROOT / "data/seed/station_search_aliases.csv").open(encoding="utf-8-sig")))
    print("aliases", len(aliases), "commas_in_alias", sum(1 for row in aliases if "," in row["alias"]))


if __name__ == "__main__":
    main()

"""Check that every default string resource has an English twin, and that placeholders match.

Reads android/app/src/{main,admin}/res/values and values-en. Does not touch data/ or secrets.
Exit 1 on a missing key, an extra key, a placeholder mismatch, or leftover Persian in values-en
except the allowed labels فارسی / English.
"""
from __future__ import annotations

import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PAIRS = [
    (ROOT / "android/app/src/main/res/values", ROOT / "android/app/src/main/res/values-en"),
    (ROOT / "android/app/src/admin/res/values", ROOT / "android/app/src/admin/res/values-en"),
    (ROOT / "android/app/src/user/res/values", ROOT / "android/app/src/user/res/values-en"),
]
SKIP = {"colors.xml", "themes.xml"}
PLACEHOLDER = re.compile(r"%\d+\$[sd]|%\d+\$\.\d+f|%[sd]")
BARE_PERCENT = re.compile(r"(?<!%)%(?!%|\d+\$[sd]|[sd]|\d+\$\.\d+f)")
PERSIAN = re.compile(r"[\u0600-\u06FF]")
ALLOW_PERSIAN = {"language_persian", "language_title", "language_hint", "language_continue"}


def resources(folder: Path) -> dict[str, str]:
    found: dict[str, str] = {}
    if not folder.is_dir():
        return found
    for path in sorted(folder.glob("*.xml")):
        if path.name in SKIP:
            continue
        root = ET.parse(path).getroot()
        for el in root:
            name = el.get("name")
            if not name:
                continue
            if el.tag == "string":
                found[name] = "".join(el.itertext())
            elif el.tag == "string-array":
                found[name] = " | ".join("".join(i.itertext()) for i in el.findall("item"))
            elif el.tag == "plurals":
                found[name] = " | ".join(
                    f"{i.get('quantity')}={''.join(i.itertext())}" for i in el.findall("item")
                )
    return found


def main() -> int:
    errors: list[str] = []
    for default, english in PAIRS:
        fa = resources(default)
        en = resources(english)
        if not english.is_dir():
            errors.append(f"missing folder {english}")
            continue
        for name in sorted(set(fa) - set(en)):
            errors.append(f"missing English: {english.name}/{name}")
        for name in sorted(set(en) - set(fa)):
            errors.append(f"extra English: {english.name}/{name}")
        for name in sorted(set(fa) & set(en)):
            if sorted(PLACEHOLDER.findall(fa[name])) != sorted(PLACEHOLDER.findall(en[name])):
                errors.append(f"placeholders differ: {name}")
            if name not in ALLOW_PERSIAN and PERSIAN.search(en[name] or ""):
                errors.append(f"Persian leftover in English: {name}")
            if BARE_PERCENT.search(en[name] or ""):
                errors.append(f"unescaped percent in English: {name}")
    if errors:
        print("\n".join(errors))
        print(f"{len(errors)} problem(s)")
        return 1
    print("localization check passed")
    return 0


if __name__ == "__main__":
    sys.exit(main())

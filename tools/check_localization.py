"""Check default and English Android string resources.

Reads android/app/src/{main,admin,user}/res/values and values-en. Does not touch data/ or secrets.
Exit 1 on missing/extra/duplicate keys, empty text, type mismatch, placeholder mismatch,
unescaped percent, plural problems, broken resource refs, or leftover Persian in values-en
except the allowed bilingual language-page labels.
"""
from __future__ import annotations

import re
import sys
import xml.etree.ElementTree as ET
from collections import Counter
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PAIRS = [
    (ROOT / "android/app/src/main/res/values", ROOT / "android/app/src/main/res/values-en"),
    (ROOT / "android/app/src/admin/res/values", ROOT / "android/app/src/admin/res/values-en"),
    (ROOT / "android/app/src/user/res/values", ROOT / "android/app/src/user/res/values-en"),
]
SKIP = {"colors.xml", "themes.xml"}
INDEXED = re.compile(r"%(\d+)\$(\.\d+)?([sdif])")
UNINDEXED = re.compile(r"%(?!%)(\.\d+)?([sdif])")
BARE_PERCENT = re.compile(r"(?<!%)%(?!%)")
PERSIAN = re.compile(r"[\u0600-\u06FF]")
REF = re.compile(r"@(string|plurals|array)/([A-Za-z0-9_]+)")
ALLOW_PERSIAN = {
    "language_persian",
    "language_title",
    "language_hint",
    "language_continue",
    "language_continue_both",
    "language_save_error",
    "language_retry",
}
EN_PLURAL_REQUIRED = {"one", "other"}
FA_PLURAL_REQUIRED = {"other"}
KINDS = {"string", "string-array", "plurals"}


class Entry:
    def __init__(self, kind: str, translatable: bool, text: str, items: list[str], quantities: dict[str, str], file: str):
        self.kind = kind
        self.translatable = translatable
        self.text = text
        self.items = items
        self.quantities = quantities
        self.file = file


def placeholders(text: str) -> list[tuple[str, str]]:
    found: list[tuple[str, str]] = []
    stripped = INDEXED.sub("", text)
    for match in INDEXED.finditer(text):
        found.append((match.group(1), (match.group(2) or "") + match.group(3)))
    auto = 1
    for match in UNINDEXED.finditer(stripped):
        found.append((str(auto), (match.group(1) or "") + match.group(2)))
        auto += 1
    return found


def unescaped_percent(text: str) -> bool:
    rest = INDEXED.sub("", text)
    rest = UNINDEXED.sub("", rest)
    rest = rest.replace("%%", "")
    return bool(BARE_PERCENT.search(rest))


def blank(text: str) -> bool:
    return not (text or "").strip()


def load_folder(folder: Path, errors: list[str], label: str) -> dict[str, Entry]:
    found: dict[str, Entry] = {}
    if not folder.is_dir():
        errors.append(f"missing folder {folder}")
        return found
    for path in sorted(folder.glob("*.xml")):
        if path.name in SKIP:
            continue
        try:
            root = ET.parse(path).getroot()
        except ET.ParseError as exc:
            errors.append(f"invalid XML {label}/{path.name}: {exc}")
            continue
        for el in list(root):
            if el.tag not in KINDS:
                continue
            name = el.get("name")
            if not name:
                errors.append(f"unnamed {el.tag} in {label}/{path.name}")
                continue
            if name in found:
                errors.append(f"duplicate key {label}/{name} in {path.name} and {found[name].file}")
                continue
            translatable = el.get("translatable", "true").lower() != "false"
            if el.tag == "string":
                text = "".join(el.itertext())
                found[name] = Entry("string", translatable, text, [], {}, path.name)
            elif el.tag == "string-array":
                items = ["".join(i.itertext()) for i in el.findall("item")]
                found[name] = Entry("string-array", translatable, " | ".join(items), items, {}, path.name)
            else:
                quantities = {i.get("quantity") or "": "".join(i.itertext()) for i in el.findall("item")}
                found[name] = Entry("plurals", translatable, " | ".join(quantities.values()), list(quantities.values()), quantities, path.name)
    return found


def texts_of(entry: Entry) -> list[str]:
    if entry.kind == "string":
        return [entry.text]
    if entry.kind == "string-array":
        return entry.items
    return list(entry.quantities.values())


def check_entry_text(name: str, entry: Entry, errors: list[str], where: str) -> None:
    parts = texts_of(entry)
    if entry.kind == "string-array" and not parts:
        errors.append(f"empty array {where}/{name}")
    if entry.kind == "plurals" and not entry.quantities:
        errors.append(f"empty plurals {where}/{name}")
    for part in parts:
        if blank(part):
            errors.append(f"empty {where}/{name}")
        if unescaped_percent(part):
            errors.append(f"unescaped percent {where}/{name}")
        for kind, ref in REF.findall(part):
            entry_refs = getattr(entry, "refs", None)
            if entry_refs is None:
                entry.refs = []
            entry.refs.append((kind, ref))


def check_refs(entries: dict[str, Entry], errors: list[str], where: str) -> None:
    names = set(entries)
    arrays = {n for n, e in entries.items() if e.kind == "string-array"}
    plurals = {n for n, e in entries.items() if e.kind == "plurals"}
    strings = {n for n, e in entries.items() if e.kind == "string"}
    for name, entry in entries.items():
        for kind, ref in getattr(entry, "refs", []):
            ok = (kind == "string" and ref in strings) or (kind == "array" and ref in arrays) or (kind == "plurals" and ref in plurals)
            if not ok and ref not in names:
                errors.append(f"broken ref {where}/{name} -> @{kind}/{ref}")
            elif not ok:
                errors.append(f"ref type mismatch {where}/{name} -> @{kind}/{ref}")


def check_pair(default: Path, english: Path, errors: list[str]) -> None:
    label_fa = f"{default.parent.parent.name}/{default.name}"
    label_en = f"{english.parent.parent.name}/{english.name}"
    fa = load_folder(default, errors, label_fa)
    en = load_folder(english, errors, label_en)
    if not english.is_dir():
        return
    for name, entry in fa.items():
        check_entry_text(name, entry, errors, label_fa)
    for name, entry in en.items():
        check_entry_text(name, entry, errors, label_en)
    check_refs(fa, errors, label_fa)
    check_refs(en, errors, label_en)

    required_fa = {n for n, e in fa.items() if e.translatable}
    required_en = set(en)
    for name in sorted(required_fa - required_en):
        errors.append(f"missing English: {label_en}/{name}")
    for name in sorted(required_en - set(fa)):
        errors.append(f"extra English: {label_en}/{name}")
    for name in sorted(n for n, e in fa.items() if not e.translatable):
        if name in en:
            errors.append(f"non-translatable key in English: {label_en}/{name}")

    for name in sorted(required_fa & required_en):
        left, right = fa[name], en[name]
        if left.kind != right.kind:
            errors.append(f"type mismatch: {name} ({left.kind} vs {right.kind})")
            continue
        if left.kind == "string-array" and len(left.items) != len(right.items):
            errors.append(f"array count differs: {name}")
        if left.kind == "plurals":
            missing_en = EN_PLURAL_REQUIRED - set(right.quantities)
            missing_fa = FA_PLURAL_REQUIRED - set(left.quantities)
            if missing_en:
                errors.append(f"English plural missing {sorted(missing_en)}: {name}")
            if missing_fa:
                errors.append(f"default plural missing {sorted(missing_fa)}: {name}")
        left_parts = texts_of(left)
        right_parts = texts_of(right)
        if left.kind == "plurals":
            for qty in sorted(set(left.quantities) & set(right.quantities)):
                if Counter(placeholders(left.quantities[qty])) != Counter(placeholders(right.quantities[qty])):
                    errors.append(f"placeholders differ: {name}/{qty}")
        else:
            for i, (a, b) in enumerate(zip(left_parts, right_parts)):
                if Counter(placeholders(a)) != Counter(placeholders(b)):
                    suffix = f"[{i}]" if left.kind == "string-array" else ""
                    errors.append(f"placeholders differ: {name}{suffix}")
            if left.kind == "string" and Counter(placeholders(left.text)) != Counter(placeholders(right.text)):
                if f"placeholders differ: {name}" not in errors:
                    errors.append(f"placeholders differ: {name}")
        if name not in ALLOW_PERSIAN:
            joined = " ".join(right_parts)
            if PERSIAN.search(joined):
                errors.append(f"Persian leftover in English: {name}")


def check(pairs: list[tuple[Path, Path]] | None = None) -> list[str]:
    errors: list[str] = []
    for default, english in pairs or PAIRS:
        check_pair(default, english, errors)
    return errors


def main(argv: list[str] | None = None) -> int:
    errors = check()
    if errors:
        print("\n".join(errors))
        print(f"{len(errors)} problem(s)")
        return 1
    print("localization check passed")
    return 0


if __name__ == "__main__":
    sys.exit(main())

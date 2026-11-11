"""Turns fully-qualified names written inside Kotlin code into imports (scripted edits leave many behind).

    python tools/inline_names.py            # report only
    python tools/inline_names.py --apply    # rewrite the files

`ir.metroyab.profile.AccessLevel.PRO` becomes `AccessLevel.PRO` plus `import ir.metroyab.profile.AccessLevel`.
A name is left alone when the short name is already taken in that file: imported from elsewhere, declared in
the file, or declared in the file's own package (that is usually why it was written in full).
Comments and string literals are not touched. Compile after applying; the compiler is the final check.
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent / "android" / "app" / "src" / "main" / "java"
PREFIX = r"(?:ir\.metroyab|androidx|kotlinx|android|java|kotlin)"
TYPE = re.compile(rf"(?<![\w.`]){PREFIX}(?:\.[a-z][A-Za-z0-9_]*)*\.([A-Z][A-Za-z0-9_]*)")
FUNC = re.compile(rf"(?<![\w.`])({PREFIX}(?:\.[a-z][A-Za-z0-9_]*)+)\.([a-z][A-Za-z0-9_]*)(?=\()")
DECL = re.compile(r"\b(?:class|object|interface|typealias|fun|val|var)\s+(?:<[^>]*>\s*)?(?:[A-Za-z0-9_.<>?, ]+\.)?([A-Za-z_][A-Za-z0-9_]*)")


def code_spans(line: str):
    """(start, end) of the parts of [line] that are code: not inside a string, not after //."""
    spans, start, i, in_str = [], 0, 0, False
    while i < len(line):
        c = line[i]
        if in_str:
            if c == "\\":
                i += 1
            elif c == '"':
                in_str, start = False, i + 1
        elif c == '"':
            spans.append((start, i))
            in_str = True
        elif line.startswith("//", i):
            spans.append((start, i))
            return spans
        i += 1
    if not in_str:
        spans.append((start, len(line)))
    return spans


def declared_in_package(folder: Path, cache={}) -> set:
    if folder not in cache:
        names = set()
        for f in folder.glob("*.kt"):
            names.update(DECL.findall(f.read_text(encoding="utf-8")))
        cache[folder] = names
    return cache[folder]


def process(path: Path, apply: bool) -> int:
    text = path.read_text(encoding="utf-8")
    lines = text.split("\n")
    imports = {m.group(1) for m in re.finditer(r"^import ([\w.]+)", text, re.M)}
    by_short = {i.rsplit(".", 1)[1]: i for i in imports}
    taken = declared_in_package(path.parent)
    new_imports, changed, in_block = set(), 0, False

    def short_ok(short: str, full: str) -> bool:
        if by_short.get(short, full) != full:
            return False
        if full in imports or full in new_imports:
            return True
        return short not in taken and not any(i.rsplit(".", 1)[1] == short for i in new_imports)

    for n, line in enumerate(lines):
        stripped = line.lstrip()
        if stripped.startswith(("import ", "package ")):
            continue
        if in_block or stripped.startswith(("/*", "*")):
            in_block = "*/" not in line and (in_block or stripped.startswith("/*"))
            continue
        if '"""' in line:
            continue
        out, pos = [], 0
        for a, b in code_spans(line):
            out.append(line[pos:a])
            part = line[a:b]

            def type_sub(m):
                nonlocal changed
                full, short = m.group(0), m.group(1)
                if not short_ok(short, full):
                    return full
                new_imports.add(full)
                changed += 1
                return short

            def func_sub(m):
                nonlocal changed
                full, short = f"{m.group(1)}.{m.group(2)}", m.group(2)
                if not short_ok(short, full):
                    return m.group(0)
                new_imports.add(full)
                changed += 1
                return short

            part = FUNC.sub(func_sub, TYPE.sub(type_sub, part))
            out.append(part)
            pos = b
        out.append(line[pos:])
        lines[n] = "".join(out)
    if changed and apply:
        add = sorted(new_imports - imports)
        last = max((i for i, l in enumerate(lines) if l.startswith("import ")), default=None)
        if last is None:
            last = next(i for i, l in enumerate(lines) if l.startswith("package "))
            add = [""] + add
        lines[last + 1:last + 1] = [f"import {i}" if i else "" for i in add]
        path.write_text("\n".join(lines), encoding="utf-8")
    return changed


if __name__ == "__main__":
    apply = "--apply" in sys.argv
    total = 0
    for f in sorted(ROOT.rglob("*.kt")):
        n = process(f, apply)
        if n:
            total += n
            print(f"{n:4d}  {f.relative_to(ROOT)}")
    print(("rewrote" if apply else "would rewrite"), total, "names")

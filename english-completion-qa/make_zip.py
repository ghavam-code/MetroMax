"""Pack the English-completion QA folder, without temporary dumps or caches."""
from __future__ import annotations

import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent
DEST = ROOT.parent / "english-completion-qa.zip"
SKIP_NAMES = {"_tmp.xml", "make_zip.py"}
SKIP_DIRS = {"__pycache__"}


def main() -> None:
    if DEST.exists():
        DEST.unlink()
    with zipfile.ZipFile(DEST, "w", compression=zipfile.ZIP_DEFLATED) as zf:
        for path in ROOT.rglob("*"):
            if not path.is_file():
                continue
            if path.name in SKIP_NAMES or any(part in SKIP_DIRS for part in path.parts):
                continue
            zf.write(path, Path("english-completion-qa") / path.relative_to(ROOT))
    print(DEST, DEST.stat().st_size)


if __name__ == "__main__":
    main()

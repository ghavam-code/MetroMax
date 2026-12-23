from collections import Counter
from pathlib import Path

ROOT = Path(__file__).resolve().parent / "emulator"


def findings(path: Path):
    serious = []
    section = ""
    case = ""
    for line in path.read_text(encoding="utf-8").splitlines():
        if line.startswith("== "):
            parts = line.split()
            section = parts[1]
            case = parts[3] if len(parts) > 3 else ""
            continue
        text = line.strip()
        if not text or text.startswith("TRUNC"):
            continue
        if text.startswith(("CLIP", "OFFSCREEN", "BELOW", "CUT")):
            serious.append((section, case, text))
    return serious


def main() -> None:
    for name in ("layout-audit-en.txt", "layout-audit-fa.txt"):
        path = ROOT / name
        if not path.exists():
            print("missing", name)
            continue
        serious = findings(path)
        print(f"=== {name} serious={len(serious)}")
        print("kinds", dict(Counter(item[2].split()[0] for item in serious)))
        print("sections", dict(Counter(item[0] for item in serious)))
        print("unique:")
        for finding, count in Counter(item[2] for item in serious).most_common():
            print(f"  {count}x {finding}")
        print("by section/case:")
        for item in serious:
            print(f"  {item[0]} {item[1]} {item[2]}")


if __name__ == "__main__":
    main()

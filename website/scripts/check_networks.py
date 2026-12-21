"""Validate published network files."""
import json
import re
from pathlib import Path

DATA = Path(__file__).resolve().parents[1] / "site" / "assets" / "data"


def main():
    problems = []
    for path in sorted(DATA.glob("*.json")):
        data = json.loads(path.read_text(encoding="utf-8"))
        seen_lines = set()
        for line in data["lines"]:
            if line["id"] in seen_lines:
                problems.append(f"{path.name}: duplicate line {line['id']}")
            seen_lines.add(line["id"])
            if len(line["stations"]) < 2:
                problems.append(f"{path.name}: line {line['id']} has no terminals")
            if len(line["stations"]) != len(set(line["stations"])):
                problems.append(f"{path.name}: repeated station on line {line['id']}")
            if not re.fullmatch(r"#[0-9A-Fa-f]{6}", line["color"]):
                problems.append(f"{path.name}: bad color on {line['id']}")
            if any(not str(name).strip() for name in line["stations"]):
                problems.append(f"{path.name}: empty station on {line['id']}")
        if not data.get("sources"):
            problems.append(f"{path.name}: missing sources")
    if problems:
        print("\n".join(problems))
        raise SystemExit(1)
    print("networks ok")


if __name__ == "__main__":
    main()

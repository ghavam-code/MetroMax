"""Write schematic line maps from the published station lists. Not a geographic map."""
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
DATA = ROOT / "site" / "assets" / "data"
OUT = ROOT / "site" / "assets" / "img"


def svg_for(network, only=None):
    lines = [line for line in network["lines"] if only is None or line["id"] in only]
    width = 920
    row = 78
    height = 36 + len(lines) * row
    parts = [
        f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {width} {height}" role="img" aria-label="نقشه خطی {network["nameFa"]}">',
        '<rect width="100%" height="100%" fill="#f7fbfe"/>',
    ]
    for index, line in enumerate(lines):
        y = 36 + index * row
        parts.append(f'<text x="16" y="{y - 12}" fill="#102641" font-size="14" font-family="Tahoma, sans-serif">{line["nameFa"]}</text>')
        stations = line["stations"]
        span = max(1, len(stations) - 1)
        parts.append(f'<line x1="24" y1="{y + 10}" x2="{width - 24}" y2="{y + 10}" stroke="{line["color"]}" stroke-width="6" stroke-linecap="round"/>')
        for station_index, name in enumerate(stations):
            x = 24 + (width - 48) * station_index / span
            parts.append(f'<circle cx="{x:.1f}" cy="{y + 10}" r="5" fill="#fff" stroke="{line["color"]}" stroke-width="3"><title>{name}</title></circle>')
        parts.append(f'<text x="24" y="{y + 32}" fill="#40586b" font-size="11" font-family="Tahoma, sans-serif">{stations[0]}</text>')
        parts.append(f'<text x="{width - 24}" y="{y + 32}" fill="#40586b" font-size="11" text-anchor="end" font-family="Tahoma, sans-serif">{stations[-1]}</text>')
    parts.append("</svg>")
    return "\n".join(parts)


def main():
    for city in ("mashhad", "isfahan", "shiraz", "tabriz"):
        network = json.loads((DATA / f"{city}.json").read_text(encoding="utf-8"))
        (OUT / f"map-{city}.svg").write_text(svg_for(network), encoding="utf-8")
    tehran = json.loads((DATA / "tehran.json").read_text(encoding="utf-8"))
    (OUT / "map-karaj.svg").write_text(svg_for(tehran, {"k2", "5", "5g"}), encoding="utf-8")
    print("maps written")


if __name__ == "__main__":
    main()

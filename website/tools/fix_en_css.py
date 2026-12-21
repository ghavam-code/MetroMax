from pathlib import Path

root = Path(__file__).resolve().parents[1] / "site" / "en"
for path in root.glob("*.html"):
    text = path.read_text(encoding="utf-8")
    updated = text.replace(
        '<link href="/assets/css/style.css?v=9">',
        '<link rel="stylesheet" href="/assets/css/style.css?v=9">',
    ).replace(
        '<link rel="stylesheet" href="/assets/css/city.css?v=1" rel="stylesheet"/>',
        '<link rel="stylesheet" href="/assets/css/city.css?v=1">',
    )
    if updated != text:
        path.write_text(updated, encoding="utf-8")
        print(path.name)

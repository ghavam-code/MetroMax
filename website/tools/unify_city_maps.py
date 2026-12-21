from pathlib import Path

root = Path(__file__).resolve().parents[1] / "site"
pages = {
    "mashhad.html": ("/assets/img/map-mashhad.svg", "نقشه جغرافیایی مترو مشهد"),
    "isfahan.html": ("/assets/img/map-isfahan.svg", "نقشه جغرافیایی مترو اصفهان"),
    "shiraz.html": ("/assets/img/map-shiraz.svg", "نقشه جغرافیایی مترو شیراز"),
    "tabriz.html": ("/assets/img/map-tabriz.svg", "نقشه جغرافیایی مترو تبریز"),
    "karaj.html": ("/assets/img/map-karaj.svg", "نقشه جغرافیایی مترو کرج"),
    "en/mashhad.html": ("/assets/img/map-mashhad.svg", "Mashhad geographic metro map"),
    "en/isfahan.html": ("/assets/img/map-isfahan.svg", "Isfahan geographic metro map"),
    "en/shiraz.html": ("/assets/img/map-shiraz.svg", "Shiraz geographic metro map"),
    "en/tabriz.html": ("/assets/img/map-tabriz.svg", "Tabriz geographic metro map"),
    "en/karaj.html": ("/assets/img/map-karaj.svg", "Karaj geographic metro map"),
}
for rel, (src, alt) in pages.items():
    path = root / rel
    text = path.read_text(encoding="utf-8")
    needle = '<div id="map" data-live'
    if "map-tehran.svg" in text or f'src="{src}"' in text:
        print("skip", rel)
        continue
    start = text.find(needle)
    end = text.find("</div>", start)
    insert = f'</div><noscript><img src="{src}" alt="{alt}"></noscript>'
    # replace the closing of the inner map div only
    text = text[:end] + insert + text[end + len("</div>"):]
    path.write_text(text, encoding="utf-8")
    print(rel)

for path in list(root.glob("*.html")) + list((root / "en").glob("*.html")):
    text = path.read_text(encoding="utf-8")
    updated = text.replace("mapdraw.js?v=6", "mapdraw.js?v=7")
    updated = updated.replace("style.css?v=11", "style.css?v=12")
    updated = updated.replace("city.css?v=1", "city.css?v=2")
    if updated != text:
        path.write_text(updated, encoding="utf-8")
        print("bump", path.name)

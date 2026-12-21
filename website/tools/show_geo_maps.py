from pathlib import Path

root = Path(__file__).resolve().parents[1] / "site"
pages = {
    "index.html": ("assets/img/map-tehran-karaj.svg", "نقشه جغرافیایی مترو تهران و کرج"),
    "en/index.html": ("/assets/img/map-tehran-karaj.svg", "Tehran and Karaj geographic metro map"),
    "tehran.html": ("/assets/img/map-tehran.svg", "نقشه جغرافیایی مترو تهران"),
    "en/tehran.html": ("/assets/img/map-tehran.svg", "Tehran geographic metro map"),
    "mashhad.html": ("/assets/img/map-mashhad.svg", "نقشه جغرافیایی مترو مشهد"),
    "en/mashhad.html": ("/assets/img/map-mashhad.svg", "Mashhad geographic metro map"),
    "isfahan.html": ("/assets/img/map-isfahan.svg", "نقشه جغرافیایی مترو اصفهان"),
    "en/isfahan.html": ("/assets/img/map-isfahan.svg", "Isfahan geographic metro map"),
    "shiraz.html": ("/assets/img/map-shiraz.svg", "نقشه جغرافیایی مترو شیراز"),
    "en/shiraz.html": ("/assets/img/map-shiraz.svg", "Shiraz geographic metro map"),
    "tabriz.html": ("/assets/img/map-tabriz.svg", "نقشه جغرافیایی مترو تبریز"),
    "en/tabriz.html": ("/assets/img/map-tabriz.svg", "Tabriz geographic metro map"),
    "karaj.html": ("/assets/img/map-karaj.svg", "نقشه جغرافیایی مترو کرج"),
    "en/karaj.html": ("/assets/img/map-karaj.svg", "Karaj geographic metro map"),
}

for rel, (src, alt) in pages.items():
    path = root / rel
    text = path.read_text(encoding="utf-8")
    figure = (
        f'<figure class="geo-map"><img src="{src}" alt="{alt}">'
        f"<figcaption>{alt}</figcaption></figure>"
    )
    if 'class="geo-map"' in text:
        print("already", rel)
    else:
        marker = '<p class="map-foot">'
        if marker not in text:
            raise SystemExit(f"no map foot in {rel}")
        text = text.replace(marker, figure + "\n" + marker, 1)
    text = text.replace("style.css?v=12", "style.css?v=13")
    text = text.replace("mapdata.js?v=3", "mapdata.js?v=4")
    path.write_text(text, encoding="utf-8")
    print(rel)

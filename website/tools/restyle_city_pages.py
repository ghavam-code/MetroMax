"""Give city and guide pages the homepage theme, interactive maps, and no OpenStreetMap credit."""
from __future__ import annotations

import re
from pathlib import Path

SITE = Path(__file__).resolve().parents[1] / "site"

THEME = """<meta name="theme-color" content="#102641">
<script>
  (function () {
    var theme;
    try { theme = localStorage.getItem("metromax-theme"); } catch (error) { console.warn("MetroMax theme preference:", error); }
    if (theme !== "light" && theme !== "dark") {
      theme = window.matchMedia("(prefers-color-scheme: light)").matches ? "light" : "dark";
    }
    document.documentElement.dataset.theme = theme;
    document.querySelector('meta[name="theme-color"]').content = theme === "light" ? "#f4faff" : "#102641";
  })();
</script>
"""

HEADER_FA = """<svg width="0" height="0" style="position:absolute" aria-hidden="true"><symbol id="train" viewBox="0 0 24 24"><path d="M12,2C8,2 4,2.5 4,6v9.5C4,17.43 5.57,19 7.5,19L6,20.5v0.5h2l2,-2h4l2,2h2v-0.5L16.5,19c1.93,0 3.5,-1.57 3.5,-3.5V6C20,2.5 16,2 12,2zM7.5,17C6.67,17 6,16.33 6,15.5S6.67,14 7.5,14 9,14.67 9,15.5 8.33,17 7.5,17zM11,10H6V6h5V10zM16.5,17c-0.83,0 -1.5,-0.67 -1.5,-1.5s0.67,-1.5 1.5,-1.5 1.5,0.67 1.5,1.5S17.33,17 16.5,17zM18,10h-5V6h5V10z"/></symbol></svg>
<header class="bar solid">
  <div class="wrap">
    <a class="brand" href="/" aria-label="مترومکس"><span class="logo"><svg viewBox="0 0 24 24"><use href="#train"/></svg></span>مترومکس</a>
    <a class="language" lang="en" hreflang="en" href="{en}">English</a>
    <button class="theme-toggle" id="theme-toggle" type="button" aria-pressed="false" hidden aria-label="حالت روشن"><svg viewBox="0 0 24 24" aria-hidden="true"><path class="moon" d="M21 13A9 9 0 0 1 11 3a9 9 0 1 0 10 10Z"/><g class="sun"><circle cx="12" cy="12" r="4"/><path d="M12 2v2m0 16v2M2 12h2m16 0h2M5 5l1 1m12 12 1 1M5 19l1-1M18 6l1-1"/></g></svg></button>
    <a class="btn primary cta" href="/#get">دانلود اپ</a>
  </div>
</header>
"""

HEADER_EN = """<svg width="0" height="0" style="position:absolute" aria-hidden="true"><symbol id="train" viewBox="0 0 24 24"><path d="M12,2C8,2 4,2.5 4,6v9.5C4,17.43 5.57,19 7.5,19L6,20.5v0.5h2l2,-2h4l2,2h2v-0.5L16.5,19c1.93,0 3.5,-1.57 3.5,-3.5V6C20,2.5 16,2 12,2zM7.5,17C6.67,17 6,16.33 6,15.5S6.67,14 7.5,14 9,14.67 9,15.5 8.33,17 7.5,17zM11,10H6V6h5V10zM16.5,17c-0.83,0 -1.5,-0.67 -1.5,-1.5s0.67,-1.5 1.5,-1.5 1.5,0.67 1.5,1.5S17.33,17 16.5,17zM18,10h-5V6h5V10z"/></symbol></svg>
<header class="bar solid">
  <div class="wrap">
    <a class="brand" href="/en/index.html" aria-label="MetroMax"><span class="logo"><svg viewBox="0 0 24 24"><use href="#train"/></svg></span>MetroMax</a>
    <a class="language" lang="fa" hreflang="fa" href="{fa}">فارسی</a>
    <button class="theme-toggle" id="theme-toggle" type="button" aria-pressed="false" hidden aria-label="Light theme"><svg viewBox="0 0 24 24" aria-hidden="true"><path class="moon" d="M21 13A9 9 0 0 1 11 3a9 9 0 1 0 10 10Z"/><g class="sun"><circle cx="12" cy="12" r="4"/><path d="M12 2v2m0 16v2M2 12h2m16 0h2M5 5l1 1m12 12 1 1M5 19l1-1M18 6l1-1"/></g></svg></button>
    <a class="btn primary cta" href="/en/index.html#get">Get app</a>
  </div>
</header>
"""

MAPS = {
    "tehran.html": ("/assets/js/mapdata.js", "نقشه تهران و کرج", "Tehran and Karaj metro map"),
    "karaj.html": ("/assets/js/map-karaj.js", "نقشه مترو کرج", "Karaj metro map"),
    "mashhad.html": ("/assets/js/map-mashhad.js", "نقشه مترو مشهد", "Mashhad metro map"),
    "isfahan.html": ("/assets/js/map-isfahan.js", "نقشه مترو اصفهان", "Isfahan metro map"),
    "shiraz.html": ("/assets/js/map-shiraz.js", "نقشه مترو شیراز", "Shiraz metro map"),
    "tabriz.html": ("/assets/js/map-tabriz.js", "نقشه مترو تبریز", "Tabriz metro map"),
}


def strip_osm(text):
    text = re.sub(r'\s*·\s*<a[^>]*openstreetmap\.org/copyright[^>]*>.*?</a>', "", text, flags=re.I)
    text = re.sub(r'\s*<a[^>]*openstreetmap\.org/copyright[^>]*>.*?</a>', "", text, flags=re.I)
    text = re.sub(r'برای تطبیق مسیر <a href="https://www\.openstreetmap\.org/search[^"]*">نقشهٔ عمومی OpenStreetMap</a> را ببینید\.\s*', "", text)
    text = re.sub(r'Compare routes on <a href="https://www\.openstreetmap\.org/search[^"]*">OpenStreetMap</a>\.\s*', "", text)
    text = re.sub(r'موقعیت پل را در <a href="https://www\.openstreetmap\.org/search[^"]*">نقشهٔ شهر</a> پیدا کنید\.\s*', "", text)
    return text


def map_block(name, english):
    src, fa_label, en_label = MAPS[name]
    label = en_label if english else fa_label
    caption = "Select a line to dim it. Moving arrows are illustrative." if english else "برای کم‌رنگ کردن هر خط، دکمهٔ آن را بزنید. فلش‌های متحرک بخشی از نمایش نمونه‌اند."
    return (
        f'<div class="map-card" id="network"><div id="map" data-live data-label="{label}"></div></div>\n'
        f'<div class="filters" id="filters" aria-label="{"Show lines" if english else "نمایش خط‌ها"}"></div>\n'
        f'<p class="map-foot">{caption}</p>'
    )


def restyle(path: Path):
    text = path.read_text(encoding="utf-8")
    english = path.parent.name == "en" or 'lang="en"' in text[:200]
    name = path.name
    text = strip_osm(text)
    text = text.replace('href="/assets/css/guides.css?v=4"', 'href="/assets/css/style.css?v=9"')
    text = text.replace('href="/assets/css/guides.css"', 'href="/assets/css/style.css?v=9"')
    if "presentation.css" not in text:
        text = text.replace(
            'href="/assets/css/style.css?v=9"',
            'href="/assets/css/style.css?v=9">\n<link rel="stylesheet" href="/assets/css/presentation.css?v=11">\n<link rel="stylesheet" href="/assets/css/city.css?v=1"',
            1,
        )
        text = text.replace(
            'href="/assets/css/style.css?v=9"/>',
            'href="/assets/css/style.css?v=9"/>\n<link href="/assets/css/presentation.css?v=11" rel="stylesheet"/>\n<link href="/assets/css/city.css?v=1" rel="stylesheet"/>',
            1,
        )
    if "theme-color" not in text:
        text = text.replace("<meta charset=\"utf-8\">", "<meta charset=\"utf-8\">\n" + THEME, 1)
        text = text.replace('<meta charset="utf-8"/>', '<meta charset="utf-8"/>\n' + THEME, 1)
    text = re.sub(r"<body>", '<body class="city-page">', text, count=1)
    if english:
        fa_href = "/" + name if name != "index.html" else "/"
        if name == "cities.html":
            fa_href = "/cities.html"
        if name == "404.html":
            fa_href = "/404.html"
        header = HEADER_EN.format(fa=fa_href)
    else:
        en_href = "/en/" + name
        header = HEADER_FA.format(en=en_href)
    text = re.sub(r"<header>.*?</header>", header, text, count=1, flags=re.S)
    if name in MAPS:
        text = re.sub(r"<figure class=\"panel\">.*?</figure>", map_block(name, english), text, count=1, flags=re.S)
        text = re.sub(r'<div class="grid">\s*<figure class="panel">.*?</figure>', '<div class="grid">\n' + map_block(name, english), text, count=1, flags=re.S)
        src = MAPS[name][0]
        scripts = (
            f'<script src="{src}"></script>\n'
            '<script src="/assets/js/mapdraw.js?v=1"></script>\n'
            '<script src="/assets/js/main.js?v=9"></script>\n'
        )
        if "mapdraw.js" not in text:
            text = text.replace('<script src="/assets/js/route.js', scripts + '<script src="/assets/js/route.js', 1)
    elif "main.js" not in text:
        text = text.replace("</body>", '<script src="/assets/js/main.js?v=9"></script>\n</body>')
    path.write_text(text, encoding="utf-8")
    print(path.relative_to(SITE))


def main():
    pages = [
        SITE / "tehran.html", SITE / "karaj.html", SITE / "mashhad.html", SITE / "isfahan.html",
        SITE / "shiraz.html", SITE / "tabriz.html", SITE / "cities.html", SITE / "404.html",
        SITE / "en" / "tehran.html", SITE / "en" / "karaj.html", SITE / "en" / "mashhad.html",
        SITE / "en" / "isfahan.html", SITE / "en" / "shiraz.html", SITE / "en" / "tabriz.html",
        SITE / "en" / "cities.html", SITE / "en" / "404.html",
    ]
    for page in pages:
        restyle(page)


if __name__ == "__main__":
    main()

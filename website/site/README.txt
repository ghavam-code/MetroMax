MetroMax - introduction site (static files only)
==================================================

Run python website/tools/prepare_download.py from the repository root before uploading.
Upload the CONTENTS of this folder (index.html, 404.html, assets/, download/) to the bucket root.
No server code or bucket listing is required. See website/README.md for release instructions.

Bucket settings
- Index document : index.html
- Error document : 404.html   (a copy of the index; any broken link lands on the home page)
- Public read    : on, for all files
- MIME types come from the file extensions: .html .css .js .svg .webp .ttf .txt
  If the service asks, fonts can be served as font/ttf and the map data as text/javascript.
- Optional: cache assets/ for a long time (Cache-Control: public, max-age=31536000) and index.html for a short one.
  If you change a file under assets/, rename it or add ?v=2 in index.html so visitors get the new one.

Before publishing (all marked in index.html with "BEFORE PUBLISHING")
1. canonical + og:image tags: they need the real https address; they are commented out now.
   Put a 1200x630 picture at assets/img/og.png if you want link previews.
2. Upload the generated download object before updating both HTML pages.
3. Check city and timetable coverage against the passenger app. The embedded map shows a sample of the
   Tehran network, with illustrative train movement. Keep the home page and the 404 fallback in sync.

Preview offline
- Double-click index.html (works from file://). Chrome, Edge and Firefox are fine.
- The initial theme follows the device setting. The header toggle remembers a choice in browser storage when available.
- The trip example goes from Karaj (Shahid Soltani) to Tajrish via lines 5, 2 and 1.

Rebuilding the map (only if the metro data changes)
- From the project root:  python website/tools/gen_map.py
  It reads the project's seed CSVs (OpenStreetMap positions) and rewrites assets/js/mapdata.js.

Attribution and licenses
- OpenStreetMap contributors (ODbL) - the linked credit appears beside the map.
- Vazirmatn font, SIL OFL 1.1 - assets/fonts/OFL-NOTICE.txt
- Microsoft Fluent Emoji (3D icons and avatars), MIT - assets/img/FLUENT_EMOJI_LICENSE.txt

Files
- index.html            the whole page (Persian, right-to-left, mobile first)
- assets/css/style.css and assets/css/presentation.css  styles
- assets/js/main.js     animations (reveal on scroll, sticky phone story, Tehran map with illustrative train movement)
- assets/js/preview.js  plays the chat and quiz examples once while in view. Their complete results are in the HTML.
- Shop, wallet, station and rank previews are static HTML. The footer contains the contact email.
- assets/js/mapdata.js  generated map data
- assets/img/poi_*.webp and medal_011.webp are selected copies of passenger app artwork
- Check city coverage, station examples, access levels and service status against the passenger app as they change.
- assets/fonts, assets/img
The animations only run while their part of the page is on screen and stop completely for visitors who ask their
device for reduced motion.

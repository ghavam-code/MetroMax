MetroMax - introduction site (static files only)
==================================================

Upload the CONTENTS of this folder (index.html, 404.html, assets/) to the root of the object storage bucket.
No build step, no server code, no external requests.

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
2. The "به‌زودی" download buttons (hero and the last section) are disabled placeholders: put the real links in.
3. Contact line in the footer ("— (به‌زودی)").
4. Statements that must stay true when the app changes: the numbers in the strip (146 stations, 10 BRT lines,
   81 places, 100 ranks) and the "light" section (measured on version 1.1.16, one phone).

Preview offline
- Double-click index.html (works from file://). Chrome, Edge and Firefox are fine.

Rebuilding the map (only if the metro data changes)
- From the project root:  python website/tools/gen_map.py
  It reads the project's seed CSVs (OpenStreetMap positions) and rewrites assets/js/mapdata.js.

Credits that must stay in the footer
- OpenStreetMap contributors (ODbL) - station positions.
- Vazirmatn font, SIL OFL 1.1 - assets/fonts/OFL-NOTICE.txt
- Microsoft Fluent Emoji (3D icons and avatars), MIT - assets/img/FLUENT_EMOJI_LICENSE.txt

Files
- index.html            the whole page (Persian, right-to-left, mobile first)
- assets/css/style.css  styles
- assets/js/main.js     animations (reveal on scroll, live station board, sticky phone story, real map with moving trains, fireworks)
- assets/js/mapdata.js  generated map data
- assets/fonts, assets/img
The animations only run while their part of the page is on screen and stop completely for visitors who ask their
device for reduced motion.

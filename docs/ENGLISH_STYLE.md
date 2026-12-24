# English style (MetroMax)

British spelling: organisation is not used in station names already published; prefer the names already on Tehran stations (`Imam`, `Shahid`) and do not rewrite them without a clear defect.

- Station, line, route and city English lives in `name_en`. Empty English falls back to Persian. Do not invent a name in Kotlin.
- Guide places keep the Persian source. English is optional: `nEn`, `dEn`, `aEn`, `hEn`, facility `tEn`, story `nEn` / `whereEn` / `storyEn`.
- Translate only text that is already published. Do not add a description where the Persian `d` is empty.
- Dates on screen: Persian = Jalali, English = Gregorian, British order (`23 December 2026`). Stored timestamps stay unchanged. Travel charts keep Iranian buckets; English column labels use the Gregorian months of that bucket (`Mar–Apr`), and the spoken name keeps the full day span (`21 Mar–20 Apr`).
- Search still finds a former English station name from `data/seed/station_search_aliases.csv`; the displayed name stays the current `name_en`.
- City-map district labels: Persian from OSM `name`; English from `data/seed/map_place_english.csv` keyed by city, kind, metres and Persian name. Regeneration reads that table. Empty English falls back to Persian. Do not invent a Latin label in Kotlin.
- After a seed English change: backup `data/metro_master.db`, then `load-seed` and `export-app` only. Do not run `update` for names alone. Keep 71 official timetable patterns.
- Check coverage with `python tools/check_english_data.py`, `python tools/check_map_english.py` and the export classes with `python tools/check_station_export.py`. Unused BRT ids (>= 5001, not on a route) stay in the seed and stay out of `metro.db`. Local publish preview: `python tools/reference_dry_run.py` (no network, no `--yes`).
- User-facing text never mentions how stations are detected.

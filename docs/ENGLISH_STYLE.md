# English style (MetroMax)

British spelling: organisation is not used in station names already published; prefer the names already on Tehran stations (`Imam`, `Shahid`) and do not rewrite them without a clear defect.

- Station, line, route and city English lives in `name_en`. Empty English falls back to Persian. Do not invent a name in Kotlin.
- Guide places keep the Persian source. English is optional: `nEn`, `dEn`, `aEn`, `hEn`, facility `tEn`, story `nEn` / `whereEn` / `storyEn`.
- Translate only text that is already published. Do not add a description where the Persian `d` is empty.
- Dates on screen: Persian = Jalali, English = Gregorian, British order (`23 December 2026`). Stored timestamps stay unchanged. Travel charts stay on Iranian months.
- User-facing text never mentions how stations are detected.

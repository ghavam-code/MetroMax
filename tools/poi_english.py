"""English labels for guide places that will actually be shown.

Generic titles are translated. Proper names reuse a reviewed English name from
the original guide, stations or map-place table when one exists. Remaining words
use a single-token reviewed dictionary, then a consistent letter transliteration.
No description, hours or address is invented.
"""
from __future__ import annotations

import csv
import json
import re
from pathlib import Path

try:
    from poi_extract import display_name, normalize_name
except ImportError:
    from tools.poi_extract import display_name, normalize_name

REPO = Path(__file__).resolve().parents[1]
GUIDE = REPO / "android/app/src/main/assets/guide/attractions.json"
STATIONS = REPO / "data/seed/stations.csv"
BRT_STATIONS = REPO / "data/seed/brt/stations.csv"
MAP_EN = REPO / "data/seed/map_place_english.csv"

_DIGITS = str.maketrans("۰۱۲۳۴۵۶۷۸۹٠١٢٣٤٥٦٧٨٩", "01234567890123456789")

# Longer titles first so «بیمارستان» wins over a shorter stem.
# prefix=True keeps English like "Ministry of X"; otherwise the title follows the name.
TITLES = (
    ("مجتمع تجاری اداری", "Commercial Complex", False),
    ("مجتمع تجاری", "Commercial Complex", False),
    ("اداره کل", "Directorate General of", True),
    ("فرهنگسرای", "Cultural Center", False),
    ("فرهنگسرا", "Cultural Center", False),
    ("وزارتخانه", "Ministry", False),
    ("بیمارستان", "Hospital", False),
    ("دانشگاه", "University", False),
    ("دانشکده", "Faculty", False),
    ("چهار راه", "Crossroads", False),
    ("چهارراه", "Crossroads", False),
    ("سه‌راه", "Junction", False),
    ("سه راه", "Junction", False),
    ("امامزاده", "Imamzadeh", False),
    ("داروخانه", "Pharmacy", False),
    ("درمانگاه", "Clinic", False),
    ("کلینیک", "Clinic", False),
    ("شهرداری", "Municipality", False),
    ("بزرگراه", "Highway", False),
    ("ورزشگاه", "Stadium", False),
    ("فروشگاه", "Store", False),
    ("ایستگاه", "Station", False),
    ("پایانه", "Terminal", False),
    ("سازمان", "Organization of", True),
    ("وزارت", "Ministry of", True),
    ("اداره", "Office of", True),
    ("سفارت", "Embassy of", True),
    ("سینما", "Cinema", False),
    ("تئاتر", "Theatre", False),
    ("بوستان", "Park", False),
    ("پاساژ", "Passage", False),
    ("مجتمع", "Complex", False),
    ("شرکت", "Company", False),
    ("میدان", "Square", False),
    ("پارک", "Park", False),
    ("موزه", "Museum", False),
    ("هتل", "Hotel", False),
    ("مسجد", "Mosque", False),
    ("فلکه", "Square", False),
)

WORDS = {
    "و": "o",
    "منطقه": "District",
    "مرکز": "Center",
    "شعبه": "Branch",
    "تامین": "Social",
    "اجتماعی": "Security",
    "خرید": "Shopping",
    "مرکزخرید": "Shopping Center",
    "خیابان": "Street",
    "خ": "St",
    "امام": "Imam",
    "شهید": "Shahid",
    "آباد": "Abad",
    "تهران": "Tehran",
}

# Character transliteration used only when no reviewed English name exists.
_LETTERS = {
    "ا": "a", "آ": "a", "ب": "b", "پ": "p", "ت": "t", "ث": "s", "ج": "j", "چ": "ch",
    "ح": "h", "خ": "kh", "د": "d", "ذ": "z", "ر": "r", "ز": "z", "ژ": "zh", "س": "s",
    "ش": "sh", "ص": "s", "ض": "z", "ط": "t", "ظ": "z", "ع": "a", "غ": "gh", "ف": "f",
    "ق": "gh", "ک": "k", "ك": "k", "گ": "g", "ل": "l", "م": "m", "ن": "n", "و": "v",
    "ه": "h", "ی": "i", "ي": "i", "ء": "", "ئ": "y", "ؤ": "o", "ة": "h",
}

_TOKEN_CACHE: dict[str, str] | None = None


def _clean(name: str) -> str:
    return display_name(name).translate(_DIGITS)


def transliterate_token(token: str) -> str:
    token = token.translate(_DIGITS)
    if re.fullmatch(r"[0-9A-Za-z.\-]+", token):
        return token
    if token == "و":
        return "o"
    out = []
    chars = list(token)
    for i, ch in enumerate(chars):
        if ch in _LETTERS:
            letter = _LETTERS[ch]
            if ch == "ه" and i == len(chars) - 1:
                letter = "eh"
            out.append(letter)
        elif ch.isdigit():
            out.append(ch)
    text = "".join(out)
    return text[:1].upper() + text[1:] if text else token


def load_token_english() -> dict[str, str]:
    global _TOKEN_CACHE
    if _TOKEN_CACHE is not None:
        return _TOKEN_CACHE
    token: dict[str, str] = {}
    pairs: list[tuple[str, str]] = []
    if GUIDE.exists():
        data = json.loads(GUIDE.read_text(encoding="utf-8"))
        for place in data.get("places", []):
            if str(place.get("src", "")) == "z":
                continue
            if place.get("n") and place.get("nEn"):
                pairs.append((display_name(place["n"]), place["nEn"]))
    for path in (STATIONS, BRT_STATIONS, MAP_EN):
        if not path.exists():
            continue
        with path.open(encoding="utf-8-sig", newline="") as fh:
            for row in csv.DictReader(fh):
                fa = display_name(row.get("name_fa") or "")
                en = (row.get("name_en") or "").strip()
                if fa and en:
                    pairs.append((fa, en))
    for fa, en in pairs:
        fa_toks = [t for t in re.split(r"\s+", fa) if t]
        en_toks = [t for t in re.split(r"\s+", en) if t]
        if len(fa_toks) == 1 and len(en_toks) == 1 and re.search(r"[A-Za-z]", en_toks[0]):
            token.setdefault(normalize_name(fa_toks[0]), en_toks[0])
    _TOKEN_CACHE = token
    return token


def english_token(token: str, tokens: dict[str, str] | None = None) -> str:
    table = tokens if tokens is not None else load_token_english()
    key = normalize_name(token)
    if token in WORDS:
        return WORDS[token]
    if key in WORDS:
        return WORDS[key]
    if key in table:
        return table[key]
    return transliterate_token(token)


def transliterate_name(name: str, tokens: dict[str, str] | None = None) -> str:
    parts = [english_token(p, tokens) for p in re.split(r"\s+", _clean(name)) if p]
    return " ".join(p for p in parts if p)


def titled_english(name: str, tokens: dict[str, str] | None = None) -> str:
    text = _clean(name)
    for fa, en, prefix in TITLES:
        if text == fa or text.startswith(fa + " ") or text.startswith(fa):
            rest = text[len(fa):].strip(" -‌")
            if not rest:
                return en
            named = transliterate_name(rest, tokens)
            if prefix:
                return f"{en} {named}".replace("  ", " ").strip()
            return f"{named} {en}".replace("  ", " ").strip()
    return transliterate_name(text, tokens)


def load_known() -> dict[str, str]:
    known: dict[str, str] = {}
    if GUIDE.exists():
        data = json.loads(GUIDE.read_text(encoding="utf-8"))
        for place in data.get("places", []):
            if str(place.get("src", "")) == "z":
                continue
            key = normalize_name(place.get("n"))
            en = (place.get("nEn") or "").strip()
            if key and en and key not in known:
                known[key] = en
    for path in (STATIONS, BRT_STATIONS):
        if not path.exists():
            continue
        with path.open(encoding="utf-8-sig", newline="") as fh:
            for row in csv.DictReader(fh):
                key = normalize_name(row.get("name_fa"))
                en = (row.get("name_en") or "").strip()
                if key and en and key not in known:
                    known[key] = en
    if MAP_EN.exists():
        with MAP_EN.open(encoding="utf-8-sig", newline="") as fh:
            for row in csv.DictReader(fh):
                key = normalize_name(row.get("name_fa"))
                en = (row.get("name_en") or "").strip()
                if key and en and key not in known:
                    known[key] = en
    return known


def load_place_phrases() -> dict[str, str]:
    try:
        from poi_place_english import PHRASES
    except ImportError:
        from tools.poi_place_english import PHRASES
    return {normalize_name(fa): en for fa, en in PHRASES.items()}


def english_for(name: str, known: dict[str, str] | None = None) -> str:
    phrases = load_place_phrases()
    key = normalize_name(name)
    if key in phrases:
        return phrases[key]
    table = known if known is not None else load_known()
    if key in table:
        return table[key]
    return titled_english(name)

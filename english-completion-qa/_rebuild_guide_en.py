"""Rebuild readable English fields for the station guide from a word list."""
from __future__ import annotations

import json
import re
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
GUIDE = ROOT / "android/app/src/main/assets/guide/attractions.json"
STORIES = ROOT / "android/app/src/main/assets/guide/stories.json"

# Reuse access, hours, descriptions, curated names and stories from the first translator.
import importlib.util
spec = importlib.util.spec_from_file_location("old", HERE / "_translate_guide.py")
old = importlib.util.module_from_spec(spec)
spec.loader.exec_module(old)

WORDS = {}
for line in (HERE / "_guide_words.tsv").read_text(encoding="utf-8").splitlines():
    if not line.strip():
        continue
    fa, _, en = line.partition("\t")
    WORDS[fa] = en

FAC = {}
for line in (HERE / "_facility_words.tsv").read_text(encoding="utf-8").splitlines():
    if not line.strip():
        continue
    fa, _, en = line.partition("\t")
    FAC[fa] = en

HEAD_LAST = {
    "مسجد", "بیمارستان", "درمانگاه", "داروخانه", "موزه", "پارک", "بوستان", "کاخ", "بازار",
    "خانه", "عمارت", "کلیسای", "فدراسیون", "شهرداری", "ورزشگاه", "دانشگاه", "ساختمان",
    "باغ", "پل", "میدان", "مدرسه", "دبیرستان", "دبستان", "پاساژ", "حمام", "تکیه",
    "حسینیه", "سقاخانه", "بازارچه", "تیمچه", "کتابخانه", "فروشگاه", "کارخانه", "مؤسسه",
    "پژوهشکده", "پژوهشگاه", "اداره", "وزارت", "سازمان", "بنیاد", "شرکت", "بانک",
    "رادیو", "روزنامه", "کلانتری", "دادستانی", "دادسرای", "هیئت", "کانون", "انجمن",
    "شبکه", "پایگاه", "مرکز", "مجتمع", "سینما", "تالار", "فرهنگسرای", "دانشسرای",
    "هنرستان", "گرمابه", "چایخانه", "قهوه", "نگارخانه", "تماشاخانه", "آرامگاه",
    "آرامستان", "یادمان", "گذر", "مجموعه", "راسته", "سرای",
}
HEAD_FIRST = {"امامزاده", "سفارت", "کنسولگری"}
DROP = {"ع", "ره", "عج", "س", "های", "ها", "ای"}
DIGITS = str.maketrans("۰۱۲۳۴۵۶۷۸۹", "0123456789")
PERSIAN = re.compile(r"[\u0600-\u06FF]")


def tokens(name: str) -> list[str]:
    name = name.replace("\u200c", " ")
    return [t for t in re.split(r"[\s،,()/]+", name) if t]


def lookup(table: dict[str, str], token: str) -> str | None:
    if token in table:
        return table[token]
    latin = token.translate(DIGITS)
    if latin in table:
        return table[latin]
    if latin.isdigit():
        return latin
    return None


def english_name(fa: str) -> str:
    if fa in old.NAMES:
        return old.NAMES[fa]
    parts = tokens(fa)
    unknown = [t for t in parts if lookup(WORDS, t) is None and t not in DROP]
    if unknown:
        raise KeyError(f"{fa}: {unknown}")
    words = [lookup(WORDS, t) or "" for t in parts if t not in DROP]
    words = [w for w in words if w]
    if not parts:
        return fa
    head = parts[0]
    if head in HEAD_FIRST:
        rest = " ".join(lookup(WORDS, t) or "" for t in parts[1:] if t not in DROP and lookup(WORDS, t))
        if head in {"سفارت", "کنسولگری"}:
            kind = "Embassy" if head == "سفارت" else "Consulate"
            return f"{kind} of {rest}".strip()
        return f"Imamzadeh {rest}".strip()
    if head in HEAD_LAST and words:
        kind = lookup(WORDS, head) or ""
        rest = " ".join(w for w in words[1:] if w != kind)
        if head == "راسته":
            return f"{rest} Row".strip() if rest else "Shopping Row"
        if head == "سرای":
            return f"Saray-e {rest}".strip() if rest else "Saray"
        return f"{rest} {kind}".strip() if rest else kind
    return " ".join(words)


def translate_facility(text: str) -> str:
    if text == "بیرون ایستگاه":
        return "Outside the station"
    if text == "داخل ایستگاه":
        return "Inside the station"
    raw = text.replace("\u200c", " ")
    parts = [t for t in re.split(r"[\s،,()/–—\-]+", raw) if t]
    unknown = [t for t in parts if lookup(FAC, t) is None]
    if unknown:
        raise KeyError(f"facility {text}: {unknown}")
    words = [lookup(FAC, t) or "" for t in parts if lookup(FAC, t)]
    out = " ".join(words)
    out = re.sub(r"\s+", " ", out).strip(" .")
    return out[0].upper() + out[1:] if out else text


def apply() -> None:
    data = json.loads(GUIDE.read_text(encoding="utf-8"))
    missing_words = []
    for place in data["places"]:
        try:
            place["nEn"] = english_name(place["n"])
        except KeyError as err:
            missing_words.append(str(err))
            continue
        if PERSIAN.search(place["nEn"]):
            missing_words.append(place["n"] + " -> " + place["nEn"])
        desc = (place.get("d") or "").strip()
        if desc:
            place["dEn"] = old.DESCS[place["n"]]
        if place.get("a"):
            place["aEn"] = old.ACCESS[place["a"]]
        if place.get("h"):
            place["hEn"] = old.HOURS[place["h"]]
    fac_missing = []
    for facility in data.get("facilities", []):
        if facility.get("t"):
            try:
                facility["tEn"] = translate_facility(facility["t"])
            except KeyError as err:
                fac_missing.append(str(err))
    if missing_words or fac_missing:
        raise SystemExit({"names": missing_words[:30], "facilities": fac_missing, "n": len(missing_words)})
    GUIDE.write_text(json.dumps(data, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
    print("places", len(data["places"]))
    for p in data["places"][80:95]:
        print(p["n"], "=>", p["nEn"])
    print("--- facilities ---")
    for f in data["facilities"][:8]:
        print(f["tEn"])


def apply_stories() -> None:
    old.apply_stories()


if __name__ == "__main__":
    apply()
    apply_stories()

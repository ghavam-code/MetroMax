"""The owner's workbook (work/tehran-metro-bale-commercial-places.xlsx) -> the station guide
(android/app/src/main/assets/guide/attractions.json):

  python tools/guide_workbook.py <workbook.xlsx> [--write]

- Toilets (sheet «سرویس بهداشتی») and bike parking (sheet «پارکینگ دوچرخه», rows marked «اعلام‌شده») become the
  guide's "facilities" (station id, kind wc|bike, the sheet's own address / place text); also kept as
  data/seed/station_facilities.csv with the source of every row.
- Places (sheet «همه مکان‌های پوسترها»): a place is added to its station when it is not there yet (names compared
  without ZWNJ, spaces, Arabic ي/ك or brackets) and it is a sight: a tourist label on the poster's map, or a kind
  that is one (religious, architecture and history, culture, commerce, green space, food, leisure, memorial,
  tourism). Places of other kinds (hospital, office, school, embassy, court, bank ...), places whose name is close
  to one already in the guide, and rows whose station is not ours are not added: they are listed in
  work/places_doubtful.md for the owner to decide.

Nothing is placed on the map: a guide place is tied to its station only, like the ones already there.
"""

import csv
import json
import re
import sys
from difflib import SequenceMatcher
from pathlib import Path

import openpyxl

REPO = Path(__file__).resolve().parents[1]
GUIDE = REPO / "android/app/src/main/assets/guide/attractions.json"
FACILITIES_CSV = REPO / "data/seed/station_facilities.csv"
DOUBTFUL = REPO / "work/places_doubtful.md"
SOURCE_KEY = "b"
SOURCE = {"title": "پوسترهای ایستگاه‌های متروی تهران (ربات بله مترو)", "url": "https://web.bale.ai/chat?uid=1381242617"}

SIGHT_KINDS = {"مذهبی": "religious", "معماری و پیشینه": "historic_house", "معماری": "historic_house", "فرهنگی": "culture",
               "تجاری": "bazaar", "فضای سبز": "park", "خوراک": "cafe", "تفریحی": "fun", "یادمان": "historic_house",
               "گردشگری": "other",
               # Owner, Nov 2026: the places of every other kind too, each under its own category.
               "درمانی": "hospital", "اداری": "office", "آموزشی": "school", "ورزشی": "sport", "اجتماعی": "social",
               "دیپلماتیک": "embassy", "خدمات عمومی": "public", "قضایی": "court", "مالی": "bank", "رسانه": "media",
               "اقامتی": "hotel"}
TOURIST_LABEL = "برچسب گردشگری نقشه"


def recategorize(p: dict) -> str:
    """The owner's merges (Nov 2026): jewels go with museums, cinema with theatre; a "sight" or star place named
    کاخ is a palace; an art or culture place named موزه is a museum, a culture one named سینما is theatre and cinema."""
    c, n = p["c"], p["n"]
    if c == "jewel":
        return "museum"
    if c == "cinema":
        return "theater"
    if c == "other" and "کاخ" in n:
        return "palace"
    if c in ("art", "culture") and "موزه" in n:
        return "museum"
    if c == "culture" and "سینما" in n:
        return "theater"
    return c
# The sheets' spelling -> ours, where normalising is not enough (normalised forms).
ALIASES = {"شهیدانباقری": "شهیدباقری"}
PERSIAN_DIGITS =str.maketrans("۰۱۲۳۴۵۶۷۸۹", "0123456789")


def norm(s: str) -> str:
    s = (s or "").replace("ي", "ی").replace("ك", "ک").replace("ة", "ه").replace("أ", "ا").replace("إ", "ا")
    s = re.sub(r"\(.*?\)", "", s).replace("الله", "اله")
    return re.sub(r"[\s‌\-–—_،,.«»\"']", "", s)


def stations() -> tuple[dict[str, list[int]], dict[int, str], dict[int, set[str]]]:
    by_name, name, lines = {}, {}, {}
    for r in csv.DictReader((REPO / "data/seed/stations.csv").open(encoding="utf-8")):
        sid = int(r["id"])
        name[sid] = r["name_fa"]
        by_name.setdefault(norm(r["name_fa"]), []).append(sid)
    line_of = {r["id"]: r["line_id"] for r in csv.DictReader((REPO / "data/seed/routes.csv").open(encoding="utf-8"))}
    for r in csv.DictReader((REPO / "data/seed/route_stops.csv").open(encoding="utf-8")):
        lines.setdefault(int(r["station_id"]), set()).add(line_of.get(r["route_id"], ""))
    return by_name, name, lines


def match(raw: str, line, by_name, lines) -> int | None:
    """Our station for the sheet's name (and line number when given, to tell same-named stations apart)."""
    key = norm(raw)
    key = ALIASES.get(key, key)
    def metro(ids):      # stations.csv also holds the BRT stops, some named like a metro station
        return [s for s in ids if any(l.startswith(("tehran-", "karaj-")) for l in lines.get(s, ()))]
    cands = metro(by_name.get(key, [])) or metro([sid for k, ids in by_name.items() for sid in ids
                                                  if k and (k in key or key in k) and min(len(k), len(key)) >= 3])
    if line:
        n = str(line).translate(PERSIAN_DIGITS).strip()
        on_line = [s for s in cands if any(l == f"tehran-{n}" or l.startswith(f"tehran-{n}") for l in lines.get(s, ()))]
        cands = on_line or cands
    cands = sorted(set(cands))
    return cands[0] if len(cands) == 1 else None


def run(path: str, write: bool) -> dict:
    wb = openpyxl.load_workbook(path, read_only=True)
    by_name, name, lines = stations()
    guide = json.loads(GUIDE.read_text(encoding="utf-8"))
    unknown_station = []

    # ---- facilities
    facilities = []
    for r in wb["سرویس بهداشتی"].iter_rows(min_row=2, values_only=True):
        line, _row, st, addr, dist, file = r[:6]
        if not st:
            continue
        sid = match(st, line, by_name, lines)
        if sid is None:
            unknown_station.append(("سرویس بهداشتی", st, line))
            continue
        text = " – ".join(x for x in (addr, dist) if x)
        facilities.append({"s": sid, "k": "wc", "t": text, "src": f"workbook:سرویس بهداشتی:{file}"})
    for r in wb["پارکینگ دوچرخه"].iter_rows(min_row=2, values_only=True):
        line, st, where, status, _ref = r[:5]
        if not st or status != "اعلام‌شده":
            continue
        sid = match(st, line, by_name, lines)
        if sid is None:
            unknown_station.append(("پارکینگ دوچرخه", st, line))
            continue
        facilities.append({"s": sid, "k": "bike", "t": where or "", "src": "workbook:پارکینگ دوچرخه"})

    # ---- places
    have = {(p["s"], norm(p["n"])) for p in guide["places"]}
    have_names = [(p["s"], p["n"], norm(p["n"])) for p in guide["places"]]
    added, doubtful, same = [], [], 0
    seen = set()
    for r in wb["همه مکان‌های پوسترها"].iter_rows(min_row=2, values_only=True):
        st, line, kind, place, how, note = r[:6]
        if not st or not place:
            continue
        sid = match(st, line, by_name, lines)
        if sid is None:
            doubtful.append((st, place, kind, "the station is not one of ours"))
            continue
        key = norm(place)
        if (sid, key) in have or key in {n for _, _, n in have_names} or key in seen:
            same += 1
            continue
        close = next((n for _, n, k in have_names if SequenceMatcher(None, k, key).ratio() >= 0.8 or (len(key) >= 5 and (key in k or k in key))), None)
        if close:
            doubtful.append((name[sid], place, kind, f"close to «{close}» already in the guide"))
            continue
        category = SIGHT_KINDS.get(kind or "") or ("other" if how and TOURIST_LABEL in how else None)
        if category is None:
            doubtful.append((name[sid], place, kind, "not a sight by its kind"))
            continue
        seen.add(key)
        added.append({"s": sid, "n": place.strip(), "c": category, "d": (note or "").strip(), "src": SOURCE_KEY})

    lines_out = ["# Places not added (owner to decide)", "",
                 f"Added: {len(added)}. Already in the guide: {same}. Listed here: {len(doubtful)}.", "",
                 "| station | place | kind | why |", "|---|---|---|---|"]
    lines_out += [f"| {s} | {p} | {k or ''} | {why} |" for s, p, k, why in doubtful]
    if unknown_station:
        lines_out += ["", "## Facility rows whose station is not ours", ""] + [f"- {sheet}: {st} (line {ln})" for sheet, st, ln in unknown_station]
    DOUBTFUL.parent.mkdir(parents=True, exist_ok=True)
    DOUBTFUL.write_text("\n".join(lines_out) + "\n", encoding="utf-8")

    if write:
        previous = {(p["s"], p["n"]): p for p in guide["places"]}
        kept = []
        for place in guide["places"] + added:
            item = {**place, "c": recategorize(place)}
            old = previous.get((item["s"], item["n"]))
            if old:
                for key in ("nEn", "dEn", "aEn", "hEn"):
                    if old.get(key):
                        item[key] = old[key]
            kept.append(item)
        guide["places"] = kept
        guide["sources"][SOURCE_KEY] = SOURCE
        old_fac = {(f["s"], f["k"], f.get("t", "")): f for f in guide.get("facilities", [])}
        guide["facilities"] = []
        for f in facilities:
            row = {k: f[k] for k in ("s", "k", "t")}
            prev = old_fac.get((row["s"], row["k"], row["t"]))
            if prev and prev.get("tEn"):
                row["tEn"] = prev["tEn"]
            guide["facilities"].append(row)
        guide["version"] = guide.get("version", 1) + 1
        GUIDE.write_text(json.dumps(guide, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
        with FACILITIES_CSV.open("w", encoding="utf-8", newline="") as f:
            w = csv.DictWriter(f, fieldnames=["station_id", "kind", "text", "source"], lineterminator="\n")
            w.writeheader()
            w.writerows({"station_id": x["s"], "kind": x["k"], "text": x["t"], "source": x["src"]} for x in facilities)
    return {"wc": sum(f["k"] == "wc" for f in facilities), "bike": sum(f["k"] == "bike" for f in facilities),
            "facility stations": len({f["s"] for f in facilities}), "places added": len(added), "already there": same,
            "doubtful": len(doubtful), "facility rows unmatched": len(unknown_station), "report": str(DOUBTFUL)}


if __name__ == "__main__":
    print(run(sys.argv[1], "--write" in sys.argv))

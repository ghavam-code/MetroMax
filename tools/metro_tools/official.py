"""Official Tehran Metro timetables (data/official/timetable.csv) vs our network.

The timetable lists every station each line's trains actually serve, so it is the most
authoritative source for "which stations exist and are open, in which order".
"""

import csv
import re
import sqlite3
from collections import defaultdict
from pathlib import Path

from . import paths
from .db import METRO_STATION

TIMETABLE_CSV = paths.DATA / "official" / "timetable.csv"
SOURCE_LINE = {"line1": "tehran-1", "line2": "tehran-2", "line3": "tehran-3", "line4": "tehran-4",
               "line5": "tehran-5", "line6": "tehran-6", "line7": "tehran-7", "mehrabad": "tehran-4", "hashtgerd": "tehran-5g"}

# Official spelling -> our station name, where normalisation alone cannot tell.
ALIASES = {
    "تهران (صادقيه)": "صادقیه",
    "تهران(صادقيه)": "صادقیه",
    "زمـزم": "زمزم",
    "كرج": "کرج (شهید سلطانی)",
    "کرج": "کرج (شهید سلطانی)",
    # "مصلی امام خمینی (ره)" contains this name too, so the loose match below cannot choose.
    "امام خميني (ره)": "امام خمینی (ره)",
    "شهيد باقري": "شهیدان باقری",
    "امام خمینی (ره)": "امام خمینی (ره)",
    "شهيد نجات اللهي": "مریم مقدس",
    "مصلي امام خميني(ره)": "مصلی",
    "شهداي هفت تير": "شهدای هفتم تیر",
    "شهيد بخارائي": "شهید بخارایی",
    "حرم مطهر امام خميني(ره)": "حرم مطهر",
    "حرم مطهر امام خميني (ره)": "حرم مطهر",
    "ميدان وليعصر (عج)": "میدان حضرت ولیعصر",
    "خواجه عبداله انصاري": "خواجه عبدالله انصاری",
    "آیت اله کاشانی": "آیت الله کاشانی",
    "شهيد آرمان": "آرمان علی وردی",
    # The Hashtgerd line (Golshahr - Mamut - Hashtgerd, tehran-5g): the timetable uses the short names (owner, Nov 2026).
    "هشتگرد": "هشتگرد (شهید قاسم سلیمانی)",
    "ماموت": "ماموت (شهید فخری زاده)",
    "شهداي 17شهريور": "شهدای هفده شهریور",
    "پايانه 1 و 2 فرودگاه مهرآباد": "فرودگاه مهرآباد ترمینال‌های ۱ و ۲",
    "پايانه 1 و 2 فرودگاه مهرآّباد": "فرودگاه مهرآباد ترمینال‌های ۱ و ۲",
    "پايانه 4 و 6 فرودگاه مهرآباد": "فرودگاه مهرآباد ترمینال‌های ۴ و ۶",
    "پايانه 4 و 6 فرودگاه مهرآّباد": "فرودگاه مهرآباد ترمینال‌های ۴ و ۶",
    "فرودگاه امام خميني(ره)": "فرودگاه امام خمینی",
    "دريافت شاهد": "شاهد باقرشهر",
    "شاهد": "شاهد باقرشهر",
    "دريافت پرند": "شهر پرند",
    "پرند": "شهر پرند",
}


def norm(name: str) -> str:
    name = name.replace("ي", "ی").replace("ك", "ک").replace("ـ", "").replace("ۀ", "ه").replace("أ", "ا")
    name = re.sub(r"[‌\s\-()]", "", name)
    return name.replace("ایستگاه", "").replace("میدان", "میدان")


def load_timetable(path: Path = TIMETABLE_CSV) -> list[dict]:
    with path.open(encoding="utf-8") as f:
        return list(csv.DictReader(f))


def official_sequences(rows: list[dict]) -> dict[tuple[str, str], list[str]]:
    """(source, sheet) -> longest station sequence served by one weekday train."""
    best: dict[tuple[str, str], list[str]] = {}
    trips: dict[tuple[str, str, str], list[tuple[int, str]]] = defaultdict(list)
    for r in rows:
        if r["day_type"] != "weekday" or r["express"] == "1":
            continue
        trips[(r["source"], r["sheet"], r["trip"])].append((int(r["seq"]), r["station"]))
    for (source, sheet, _), stops in trips.items():
        names = [s for _, s in sorted(stops)]
        if len(names) > len(best.get((source, sheet), [])):
            best[(source, sheet)] = names
    return best


def match_station(official: str, ours: dict[str, int]) -> int | None:
    name = ALIASES.get(official.strip(), official)
    key = norm(name)
    if key in ours:
        return ours[key]
    # Official names often add or drop "شهید" / "میدان" / "دانشگاه".
    for prefix in ("شهید", "میدان", "دانشگاه"):
        if key.startswith(prefix) and key[len(prefix):] in ours:
            return ours[key[len(prefix):]]
        if prefix + key in ours:
            return ours[prefix + key]
    candidates = [sid for k, sid in ours.items() if key and (key in k or k in key) and min(len(key), len(k)) >= 4]
    return candidates[0] if len(candidates) == 1 else None


def compare(conn: sqlite3.Connection, rows: list[dict]) -> list[str]:
    ours = {norm(n): sid for sid, n in conn.execute(f"SELECT id, name_fa FROM station WHERE {METRO_STATION}")}
    name = dict(conn.execute(f"SELECT id, name_fa FROM station WHERE {METRO_STATION}"))
    line_stops: dict[str, list[tuple[int, int]]] = defaultdict(list)
    for route_id, line_id, sid, service in conn.execute(
            "SELECT s.route_id, r.line_id, s.station_id, s.service FROM route_stop s JOIN route r ON r.id = s.route_id"):
        line_stops[line_id].append((sid, service))
    out = []
    for (source, sheet), names in sorted(official_sequences(rows).items()):
        line = SOURCE_LINE.get(source)
        matched = [(n, match_station(n, ours)) for n in names]
        unknown = [n for n, sid in matched if sid is None]
        served = {sid for _, sid in matched if sid is not None}
        ours_line = {sid for sid, _ in line_stops.get(line, [])}
        passed_ours = {sid for sid, service in line_stops.get(line, []) if service == 0}
        out.append(f"{source} [{sheet}] {len(names)} stations: {names[0]} -> {names[-1]}")
        if unknown:
            out.append(f"   not in our data: {', '.join(unknown)}")
        open_but_marked = sorted(served & passed_ours)
        if open_but_marked:
            out.append(f"   served by trains but marked 'no stop' by us: {', '.join(name[s] for s in open_but_marked)}")
        if source != "mehrabad":
            missing = sorted(ours_line - served - passed_ours)
            if missing:
                out.append(f"   ours, not served by the timetable: {', '.join(name[s] for s in missing)}")
    return out

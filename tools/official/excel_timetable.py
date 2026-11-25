"""The Tehran timetables in the owner's workbook (work/tehran-metro-bale-commercial-places.xlsx: one sheet per line,
the tables of each direction and day stacked, same layout as the official .xls files) -> the rows of
data/official/timetable.csv, and how far they are from the timetable the app has now.

  python tools/official/excel_timetable.py <workbook.xlsx> [--write]

Report: work/timetable_diff.md. Per table (line, direction, day): trains in each, first and last train, and the
time differences of the trains matched by their departure order (median and largest over every station time).
--write replaces data/official/timetable.csv with the workbook's tables (the old file is kept next to it as
timetable.before-excel.csv); then `python -m metro_tools update` rebuilds the patterns.
"""

import csv
import datetime as dt
import re
import shutil
import sys
from collections import defaultdict
from pathlib import Path
from statistics import median

import openpyxl

REPO = Path(__file__).resolve().parents[2]
TIMETABLE = REPO / "data" / "official" / "timetable.csv"
REPORT = REPO / "work" / "timetable_diff.md"
SHEETS = {"خط ۱": "line1", "خط ۲": "line2", "خط ۳": "line3", "خط ۴": "line4", "خط ۵": "line5", "خط ۶": "line6",
          "خط ۷": "line7", "فرودگاه مهرآباد": "mehrabad", "شهر پرند": "parand", "هشتگرد": "hashtgerd"}
DAY_TYPES = (("پنجشنبه", "thursday"), ("پنج شنبه", "thursday"), ("جمعه", "friday"), ("تعطيل", "friday"),
             ("تعطیل", "friday"), ("عادي", "weekday"), ("عادی", "weekday"))
HEADWAY = ("هدوي", "هدوی", "سرفاصله")
SOURCES_USED = {"line1", "line2", "line3", "line4", "line5", "line6", "line7", "mehrabad", "parand", "hashtgerd"}


def norm(s: str) -> str:
    s = (s or "").replace("ي", "ی").replace("ك", "ک").replace("‌", " ").replace("ّ", "")
    return re.sub(r"[\s\-]+", " ", s).strip()


def day_type(name: str) -> str:
    for key, value in DAY_TYPES:
        if key in name:
            return value
    return "any"          # Parand: one table per direction for every day


def seconds(v) -> int | None:
    if isinstance(v, dt.time):
        return v.hour * 3600 + v.minute * 60 + v.second
    if isinstance(v, dt.datetime):
        return v.hour * 3600 + v.minute * 60 + v.second
    if isinstance(v, float) and 0 < v < 1.5:
        return round(v * 86400)
    return None


SLIPS: list[str] = []          # station times the parser dropped (a time going back within a trip)


def clock(s: int) -> str:
    return f"{s // 3600:02d}:{s % 3600 // 60:02d}:{s % 60:02d}"


def parse(path: Path) -> list[dict]:
    wb = openpyxl.load_workbook(path, read_only=True)
    index = defaultdict(set)
    for row in wb["فهرست برنامه حرکت"].iter_rows(min_row=2, values_only=True):
        if row[0]:
            index[row[0]].add(row[1].strip())
    out = []
    for sheet_name, source in SHEETS.items():
        rows = [list(r) for r in wb[sheet_name].iter_rows(values_only=True)]
        tables = [i for i, r in enumerate(rows) if isinstance(r[0], str) and r[0].strip() in index[sheet_name]]
        for k, start in enumerate(tables):
            end = tables[k + 1] if k + 1 < len(tables) else len(rows)
            name = rows[start][0].strip()
            block = rows[start + 1:end]
            title = next((c.strip() for r in block for c in r if isinstance(c, str) and (" به " in c or "بسمت" in c)), name)
            header_at = next((i for i, r in enumerate(block) if any(isinstance(c, str) and c.strip().startswith(HEADWAY) for c in r)), None)
            unlabeled = False
            if header_at is None:
                # A header whose headway column has no label (line 4, Kolahdooz weekday): station names from the third
                # column on, times under them in the next row.
                header_at = next((i for i, r in enumerate(block[:-1]) if r[0] is None and r[1] is None and isinstance(r[2], str)
                                  and seconds(block[i + 1][2]) is not None), None)
                unlabeled = header_at is not None
            branch = header_at is None
            if branch:
                header_at = next((i for i, r in enumerate(block)
                                  if sum(1 for c in r if isinstance(c, str) and c.strip()) >= 3
                                  and any(isinstance(c, str) and c.strip().startswith("اعزام از") for c in r)), None)
            if header_at is None:
                print(f"  no header: {sheet_name} / {name}")
                continue
            header = block[header_at]
            hw_col = None if branch else 1 if unlabeled else next(c for c, v in enumerate(header) if isinstance(v, str) and v.strip().startswith(HEADWAY))
            stations = [(c, re.sub(r"^(اعزام از|دريافت|دریافت)\s*", "", re.sub(r"\s+", " ", v)).strip())
                        for c, v in enumerate(header) if isinstance(v, str) and v.strip() and c != hw_col]
            trip_no = 0
            used: set[int] = set()       # a sheet may number two trains alike (line 6, Friday): the second gets a new one
            for r in block[header_at + 1:]:
                times = [(st, seconds(r[c])) for c, st in stations if c < len(r)]
                times = [(st, t) for st, t in times if t is not None]
                # Past midnight the clock starts again at 00:xx: such times belong to the next day (+24 h). A time
                # that goes back by less (a slip in the sheet) is dropped and listed, never guessed.
                fixed, prev = [], None
                for st, t in times:
                    if prev is not None and t < prev:
                        if t + 86400 - prev <= 2 * 3600:
                            t += 86400
                        else:
                            SLIPS.append(f"{sheet_name} / {name}: {st} {clock(t)} after {clock(prev % 86400)}")
                            continue
                    fixed.append((st, t))
                    prev = t
                times = fixed
                if len(times) < 2:
                    continue
                trip_no += 1
                nums = [v for v in r[:hw_col] if isinstance(v, (int, float)) and not isinstance(v, bool)] if hw_col else []
                raw_hw = r[hw_col] if hw_col is not None else None
                hw = raw_hw if isinstance(raw_hw, (int, float)) else int(raw_hw) if isinstance(raw_hw, str) and raw_hw.strip().isdigit() else None
                express = hw_col is not None and isinstance(r[hw_col], str) and "EXP" in r[hw_col].upper()
                trip = int(nums[0]) if nums else trip_no
                if trip in used:
                    trip = max(used) + 1
                used.add(trip)
                day = day_type(name if not branch else title)
                # A weekday table "Saturday to Thursday" (Hashtgerd) has no Thursday table of its own: it serves both.
                days = [(name, day)] + ([(name + " (پنجشنبه)", "thursday")] if day == "weekday" and "تا پنجشنبه" in norm(title).replace(" ", " ") else [])
                for sheet_as, day_as in days:
                    for seq, (st, t) in enumerate(times):
                        out.append({"source": source, "sheet": sheet_as, "title": title.replace("\n", " "), "day_type": day_as,
                                    "trip": trip, "express": int(express), "headway_min": "" if hw is None else int(hw),
                                    "seq": seq, "station": st, "time": clock(t)})
    return out


def _tables(rows):
    t = defaultdict(lambda: defaultdict(list))
    for r in rows:
        t[(r["source"], norm(r["sheet"]))][(int(r["trip"]))].append((norm(r["station"]), _s(r["time"])))
    return t


def _s(hms: str) -> int:
    h, m, s = (int(x) for x in hms.split(":"))
    return h * 3600 + m * 60 + s


def compare(new: list[dict], old: list[dict]) -> list[str]:
    tn, to = _tables(new), _tables(old)
    lines = ["# Timetable: workbook vs the app", "",
             "Trains matched by departure order. Δ = workbook minus app, in minutes, over every station time of the matched trains.", "",
             "| line | table | trains (workbook / app) | first train | last train | median Δ | largest Δ |", "|---|---|---|---|---|---|---|"]
    for key in sorted(set(tn) | set(to)):
        a, b = tn.get(key), to.get(key)
        if not a or not b:
            lines.append(f"| {key[0]} | {key[1]} | {len(a or {})} / {len(b or {})} | only in the {'workbook' if a else 'app'} | | | |")
            continue
        ta = sorted(a.values(), key=lambda v: v[0][1])
        tb = sorted(b.values(), key=lambda v: v[0][1])
        deltas = []
        for x, y in zip(ta, tb):
            yd = dict(y)
            deltas += [(t - yd[st]) / 60 for st, t in x if st in yd]
        first = (ta[0][0][1] - tb[0][0][1]) / 60
        last = (ta[-1][0][1] - tb[-1][0][1]) / 60
        md = median(abs(d) for d in deltas) if deltas else float("nan")
        mx = max((abs(d) for d in deltas), default=float("nan"))
        lines.append(f"| {key[0]} | {key[1]} | {len(ta)} / {len(tb)} | {clock(ta[0][0][1])[:5]} vs {clock(tb[0][0][1])[:5]} ({first:+.0f}) | "
                     f"{clock(ta[-1][0][1])[:5]} vs {clock(tb[-1][0][1])[:5]} ({last:+.0f}) | {md:.1f} | {mx:.0f} |")
    return lines


def main(path: str, write: bool) -> None:
    new = parse(Path(path))
    old = list(csv.DictReader(TIMETABLE.open(encoding="utf-8")))
    REPORT.parent.mkdir(parents=True, exist_ok=True)
    slips = ["", "## Times dropped (going back within a trip)", ""] + [f"- {s}" for s in SLIPS] if SLIPS else []
    REPORT.write_text("\n".join(compare(new, old) + slips) + "\n", encoding="utf-8")
    print(f"workbook rows {len(new)}, app rows {len(old)} -> {REPORT}")
    if write:
        backup = TIMETABLE.with_name("timetable.before-excel.csv")
        if not backup.exists():        # the first write keeps the official-xls version; later writes do not overwrite it
            shutil.copyfile(TIMETABLE, backup)
        new = [r for r in new if r["source"] in SOURCES_USED]
        have = {(r["source"], norm(r["sheet"])) for r in new}
        kept = [r for r in old if (r["source"], norm(r["sheet"])) not in have]     # tables the workbook lacks
        with TIMETABLE.open("w", encoding="utf-8", newline="") as f:
            w = csv.DictWriter(f, fieldnames=list(old[0].keys()), lineterminator="\n")
            w.writeheader()
            w.writerows(new + kept)
        print(f"kept from the app (not in the workbook): {sorted({(r['source'], r['sheet']) for r in kept})}")
        print(f"written {TIMETABLE}")


if __name__ == "__main__":
    main(sys.argv[1], "--write" in sys.argv)

"""One-off converter: official Tehran Metro station timetables (.xls) -> data/official/timetable.csv.

Needs xlrd (only for this script; the rest of tools/ stays stdlib-only):
    python -m venv .xlsenv && .xlsenv\\Scripts\\pip install xlrd
    .xlsenv\\Scripts\\python tools\\official\\convert_timetables.py data\\official

Each workbook has one sheet per (direction, day type). In a sheet, the header row holds
the station names (with segment-time numbers between them), every following row is one
train: a trip number, an optional headway ("هدوي", minutes) and the time at each station
as a fraction of a day. Empty cell = the train does not serve that station.
"""

import csv
import glob
import os
import re
import sys

import xlrd

DAY_TYPES = (("پنجشنبه", "thursday"), ("پنج شنبه", "thursday"), ("جمعه", "friday"), ("تعطيل", "friday"),
             ("تعطیل", "friday"), ("عادي", "weekday"), ("عادی", "weekday"))


def day_type(sheet_name: str) -> str:
    for key, value in DAY_TYPES:
        if key in sheet_name:
            return value
    return "unknown"


def clock(fraction: float) -> str:
    seconds = round(fraction * 86400)
    return f"{seconds // 3600:02d}:{seconds % 3600 // 60:02d}:{seconds % 60:02d}"


def parse_sheet(sheet):
    header_row = next((r for r in range(min(sheet.nrows, 12))
                       if any(str(v).strip().startswith("هدوي") or str(v).strip() == "هدوی" for v in sheet.row_values(r))),
                      None)
    if header_row is None:
        return parse_branch_sheet(sheet)
    header = sheet.row_values(header_row)
    stations = [(c, re.sub(r"\s+", " ", str(v)).strip()) for c, v in enumerate(header)
                if isinstance(v, str) and v.strip() and not v.strip().startswith("هدوي") and v.strip() != "هدوی"]
    headway_col = next(c for c, v in enumerate(header) if isinstance(v, str) and v.strip().startswith(("هدوي", "هدوی")))
    title = ""
    for r in range(header_row):
        texts = [str(v).strip() for v in sheet.row_values(r) if isinstance(v, str) and " به " in str(v)]
        if texts:
            title = texts[0]
    trips = []
    for r in range(header_row + 1, sheet.nrows):
        row = sheet.row_values(r)
        numbers = [v for v in row[:headway_col] if isinstance(v, float)]
        if not numbers:
            continue
        trip = int(numbers[-1])
        headway = row[headway_col]
        express = isinstance(headway, str) and "EXP" in headway.upper()
        times = [(name, row[c]) for c, name in stations if isinstance(row[c], float) and 0 < row[c] < 1.5]
        if len(times) >= 2:
            trips.append((trip, headway if isinstance(headway, float) else None, express, times))
    return title, trips


def parse_branch_sheet(sheet):
    """Branch layout (Parand): a header row "اعزام از X | ... | دريافت Y", then rows of times."""
    for r in range(min(sheet.nrows, 12)):
        row = sheet.row_values(r)
        names = [str(v).strip() for v in row if isinstance(v, str) and v.strip()]
        if len(names) >= 3 and names[0].startswith("اعزام از"):
            cols = [c for c, v in enumerate(row) if isinstance(v, str) and v.strip()]
            stations = [(c, re.sub(r"^(اعزام از|دريافت)\s*", "", str(row[c]).strip())) for c in cols]
            trips = []
            for k, rr in enumerate(range(r + 1, sheet.nrows), start=1):
                vals = sheet.row_values(rr)
                times = [(name, vals[c]) for c, name in stations if isinstance(vals[c], float) and 0 < vals[c] < 1.5]
                if len(times) >= 2:
                    trips.append((k, None, False, times))
            return sheet.name, trips
    return None, []


def main(base: str) -> None:
    files = sorted(glob.glob(os.path.join(base, "extracted", "*.xls")))
    out_path = os.path.join(base, "timetable.csv")
    rows = 0
    with open(out_path, "w", encoding="utf-8", newline="") as f:
        w = csv.writer(f, lineterminator="\n")
        w.writerow(["source", "sheet", "title", "day_type", "trip", "express", "headway_min", "seq", "station", "time"])
        for path in files:
            source = os.path.basename(path).split("__")[0]
            book = xlrd.open_workbook(path)
            for sheet in book.sheets():
                title, trips = parse_sheet(sheet)
                print(f"{source:10} {sheet.name:28} trips={len(trips):4}  {title}")
                for trip, headway, express, times in trips:
                    for seq, (station, t) in enumerate(times):
                        w.writerow([source, sheet.name.strip(), title, day_type(sheet.name), trip, int(express),
                                    "" if headway is None else int(headway), seq, station, clock(t)])
                        rows += 1
    print(f"-> {out_path}: {rows} rows")


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else "data/official")

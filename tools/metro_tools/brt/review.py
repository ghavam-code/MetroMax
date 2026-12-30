"""Recompute nearest interchange choices from the active directed routes, per physical stop."""

import sqlite3
from collections import defaultdict
from contextlib import closing
from pathlib import Path

from .transfers import CUTOFF_M, approved_rows, distance, paths, seed


def key(row):
    return int(row["metro_id"]), int(row["platform_id"]), row["line_id"], row["direction"]


def validate(rows, metro, platforms):
    """Fail closed on mismatched directions or stale endpoints before exporting a revision."""
    import math

    seen = set()
    for row in rows:
        k = key(row)
        mid, sid, line, direction = k
        if k in seen or mid not in metro or (sid, line, direction) not in platforms:
            raise ValueError(f"Unknown or duplicate crossing {k}")
        metres = float(row["walk_m"])
        if not math.isfinite(metres) or metres <= 0 or int(row["walk_s"]) < 0:
            raise ValueError(f"Invalid walk {k}")
        if (row["enter"], row["exit"]) not in {("1", "1"), ("0", "1"), ("1", "0")}:
            raise ValueError(f"Invalid permissions {k}")
        seen.add(k)


def candidates(outside=None, *, source_map=None, transfers=None):
    """Closest per metro, then only alternatives providing another line or missing direction."""
    folder = paths.SEED / "brt"
    from .approved import apply_groups
    source = apply_groups(seed.read_csv(folder / "source_map.csv")) if source_map is None else source_map
    ids = {int(r["station_id"]): r for r in source}
    patterns = {r["route_id"]: r for r in seed.read_csv(folder / "patterns.csv")}
    metro, groups, platforms = {}, defaultdict(dict), set()
    lines = defaultdict(set)
    with closing(sqlite3.connect(paths.APP_DB.as_uri() + "?mode=ro&immutable=1", uri=True)) as db:
        for sid, name, x, y, rid, line, ref in db.execute("""
            SELECT s.id,s.name_fa,s.lat,s.lon,r.id,l.id,l.ref FROM station s
            JOIN route_stop t ON t.station_id=s.id JOIN route r ON r.id=t.route_id
            JOIN line l ON l.id=r.line_id WHERE s.active=1 AND l.active=1 AND t.service=1
            AND s.lat IS NOT NULL AND s.lon IS NOT NULL ORDER BY s.id,r.id"""):
            if line.startswith(("tehran-", "karaj-")):
                metro[sid] = (name, x, y)
                lines[sid].add(ref)
            elif line.startswith("brt-"):
                r = patterns[rid]
                direction = r["direction"]
                logical = int(ids[sid]["logical_id"])
                group = groups[line, logical]
                if r["line_id"] != line or direction in group:
                    raise ValueError(f"Ambiguous platform {rid} {sid}")
                group[direction] = {
                    "platform_id": sid,
                    "code": ids[sid]["source_station_code"],
                    "direction": direction,
                    "terminal": r["destination"],
                    "number": r["number"],
                    "name": name,
                    "lat": x,
                    "lon": y,
                }
                platforms.add((sid, line, direction))
    active = approved_rows() if transfers is None else transfers
    validate(active, metro, platforms)
    approved = {key(r): r for r in active}
    result = []
    for mid, (station, x, y) in metro.items():
        choices = []
        for (line, logical), pair in groups.items():
            ds = {d: distance((x, y), (p["lat"], p["lon"])) for d, p in pair.items()}
            if min(ds.values()) <= CUTOFF_M:
                choices.append((min(ds.values()), line, logical, ds))
        if not choices and outside is not None:
            dist, sid, _, _, nearest = min(
                (distance((x, y), (p["lat"], p["lon"])), p["platform_id"], p["number"], p["direction"], p)
                for pair in groups.values()
                for p in pair.values()
            )
            outside.append(
                [
                    station,
                    mid,
                    "، ".join(sorted(lines[mid])),
                    nearest["name"],
                    int(nearest["number"]),
                    nearest["direction"],
                    dist,
                    sid,
                ]
            )
        covered = set()
        for gap, line, logical, ds in sorted(choices):
            eligible = {(line, d) for d, dist in ds.items() if dist <= CUTOFF_M}
            pair = groups[line, logical]
            approved_pair = any((mid, p["platform_id"], line, d) in approved for d, p in pair.items())
            if not eligible - covered and not approved_pair:
                continue
            for d, p in sorted(pair.items()):
                if ds[d] > CUTOFF_M:
                    continue
                a = approved.get((mid, p["platform_id"], line, d))
                result.append(
                    dict(
                        **p,
                        metro_id=mid,
                        metro=station,
                        metro_lines="، ".join(sorted(lines[mid])),
                        metro_lat=x,
                        metro_lon=y,
                        line_id=line,
                        logical_id=logical,
                        primary=not covered,
                        metres=ds[d],
                        nearest=gap,
                        approved=bool(a),
                        walk_s=int(a["walk_s"]) if a else None,
                        enter=a["enter"] if a else None,
                        exit=a["exit"] if a else None,
                    )
                )
            covered.update(eligible)
    if {key(r) for r in result if r["approved"]} != set(approved):
        raise ValueError("Approved crossing outside review range")
    return result


def workbook(path: Path):
    """Make a new workbook. Never overwrite the owner's decisions."""
    from openpyxl import Workbook
    from openpyxl.styles import Alignment, Font, PatternFill
    from openpyxl.utils import get_column_letter
    from openpyxl.worksheet.datavalidation import DataValidation

    from .transfers import old_nearest

    outside = []
    rows = candidates(outside)
    old = old_nearest()
    pairs = defaultdict(dict)
    for r in rows:
        pairs[r["metro_id"], r["line_id"], r["logical_id"]][r["direction"]] = r
    book = Workbook()
    book.remove(book.active)

    def sheet(title, headers, widths, freeze):
        s = book.create_sheet(title)
        s.sheet_view.rightToLeft = True
        s.freeze_panes = freeze
        s.append(headers)
        for i, width in enumerate(widths, 1):
            s.column_dimensions[get_column_letter(i)].width = width
        return s

    titles = [
        "مترو",
        "خط مترو",
        "ایستگاه BRT",
        "خط BRT",
        "نزدیک‌ترین فاصله (متر)",
        "پایانه B",
        "متر B",
        "مسیر B",
        "پایانه R",
        "متر R",
        "مسیر R",
        "وضعیت فعال",
        "شناسه مترو",
        "شناسه منطقی",
        "نام قبلی BRT",
    ]
    main, alt = [
        sheet(t, titles, [26, 13, 28, 12, 17, 28, 12, 14, 28, 12, 14, 17, 14, 16, 24], "D2")
        for t in ("نزدیک‌ترین", "خط یا جهت دیگر")
    ]
    detail = sheet(
        "بررسی سکوها",
        [
            "مترو",
            "ایستگاه BRT",
            "خط",
            "جهت",
            "به سمت",
            "متر مستقیم",
            "پیاده",
            "وضعیت فعلی",
            "نظر مترو به سکو",
            "نظر سکو به مترو",
            "زمان پیشنهادی (ثانیه)",
            "یادداشت",
            "شناسه مترو",
            "شناسه سکو",
            "کد منبع",
            "عرض مترو",
            "طول مترو",
            "عرض سکو",
            "طول سکو",
            "مجوز خروج از مترو",
            "مجوز ورود به مترو",
        ],
        [25, 28, 10, 9, 27, 13, 14, 16, 19, 19, 18, 30, 14, 15, 14, 17, 17, 17, 17, 15, 15],
        "E2",
    )
    for pair in pairs.values():
        r = min(pair.values(), key=lambda z: z["metres"])
        s = main if r["primary"] else alt
        active = sum(p["approved"] for p in pair.values())
        status = "تأیید" if active == len(pair) else "بخشی" if active else "بررسی نشده"
        s.append(
            [r["metro"], r["metro_lines"], r["name"], int(r["number"]), r["nearest"]]
            + [None] * 6
            + [status, r["metro_id"], r["logical_id"], old.get(r["metro_id"], {}).get("brt_name")]
        )
        for d, p in pair.items():
            url = (
                "https://www.google.com/maps/dir/?api=1&travelmode=walking"
                f"&origin={p['metro_lat']},{p['metro_lon']}&destination={p['lat']},{p['lon']}"
            )
            col = 6 if d == "B" else 9
            for j, val in enumerate([p["terminal"], p["metres"], "مسیر"]):
                s.cell(s.max_row, col + j, val)
            s.cell(s.max_row, col + 2).hyperlink = url
            detail.append(
                [
                    p["metro"],
                    p["name"],
                    int(p["number"]),
                    d,
                    p["terminal"],
                    p["metres"],
                    "مسیر",
                    "تأیید" if p["approved"] else "بررسی نشده",
                    None,
                    None,
                    p["walk_s"],
                    None,
                    p["metro_id"],
                    p["platform_id"],
                    int(p["code"]),
                    p["metro_lat"],
                    p["metro_lon"],
                    p["lat"],
                    p["lon"],
                    p["exit"],
                    p["enter"],
                ]
            )
            detail.cell(detail.max_row, 7).hyperlink = url
    dv = DataValidation(
        type="list", formula1='"تأیید,رد,بررسی نشده"', allow_blank=True, showErrorMessage=True
    )
    detail.add_data_validation(dv)
    dv.add(f"I2:J{detail.max_row}")
    missing = sheet(
        "خارج از شعاع",
        [
            "مترو",
            "شناسه مترو",
            "خط مترو",
            "نزدیک‌ترین سکوی داده‌شده",
            "خط BRT",
            "جهت",
            "فاصله مستقیم (متر)",
            "شناسه سکو",
        ],
        [30, 15, 14, 32, 12, 10, 19, 14],
        "B2",
    )
    for row in outside:
        missing.append(row)
    for s in book:
        s.auto_filter.ref = s.dimensions
        for i, row in enumerate(s.rows, 1):
            s.row_dimensions[i].height = 37
            for c in row:
                edit = s == detail and 9 <= c.column <= 12 and i > 1
                color = (
                    "123452"
                    if i == 1
                    else "FFF1C7"
                    if edit
                    else "E3F6E8"
                    if c.value == "تأیید"
                    else "EBF4FB"
                    if i % 2 == 0
                    else "FFFFFF"
                )
                c.fill = PatternFill("solid", fgColor=color)
                c.font = Font(
                    name="Tahoma",
                    bold=i == 1,
                    color="FFFFFF" if i == 1 else "1467BC" if c.hyperlink else "163753",
                )
                c.alignment = Alignment(horizontal="center", vertical="center", wrap_text=True)
                if isinstance(c.value, float):
                    c.number_format = "0.0000000" if s == detail and c.column >= 16 else "0.00"
    info = sheet("راهنما", ["موضوع", "روش بررسی"], [27, 92], "B2")
    for title, desc in [
        ("دامنه", "مترو تهران و کرج و خطوط ۱۰۱ تا ۱۱۰. فاصله مستقیم حداکثر ۶۰۰ متر پیش از گرد کردن."),
        ("انتخاب", "برای هر مترو یک نزدیک‌ترین گزینه آمده است. شیت دوم فقط خط یا جهت اضافه را نشان می‌دهد."),
        ("خارج از شعاع", "این شیت فقط برای کنترل پوشش داده است. هیچ‌یک از این جفت‌ها پیشنهاد انتقال نیست."),
        (
            "فاصله",
            "خانه خالی یعنی این جهت در شعاع بررسی سکو ندارد. لینک مسیر را برای بررسی دسترسی پیاده باز کنید.",
        ),
        (
            "نظر مالک",
            "در شیت بررسی سکوها فقط خانه‌های زرد را پر کنید. نظر شما جدای از مجوز فعال است و خودکار منتشر نمی‌شود.",
        ),
        (
            "جهت",
            "B و R جهت اتوبوس هستند. ورود و خروج مترو دو مجوز مستقل دارند. ۱ یعنی مجاز و ۰ یعنی غیرمجاز.",
        ),
    ]:
        info.append([title, desc])
        info.row_dimensions[info.max_row].height = 40
        info.cell(info.max_row, 2).alignment = Alignment(wrap_text=True, horizontal="right")
    with path.open("xb") as out:
        book.save(out)
    print(main.max_row - 1, alt.max_row - 1, detail.max_row - 1)


if __name__ == "__main__":
    import sys

    workbook(Path(sys.argv[1]))

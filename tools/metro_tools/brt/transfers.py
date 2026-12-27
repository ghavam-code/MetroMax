"""Generate a separate non-routing review workbook. Never overwrite owner edits."""
from collections import defaultdict
from pathlib import Path
import csv
import math
import sqlite3

from openpyxl import Workbook, load_workbook
from openpyxl.styles import Font, PatternFill, Alignment
from openpyxl.worksheet.datavalidation import DataValidation

from .. import paths, seed
from .directional import save

ROOT = Path(__file__).resolve().parents[3]
OUT = ROOT / "work/poi-brt-final-qa/06-routing"
OLD = ROOT / "work/Metro-BRT.xlsx"
CUTOFF_M = 600.0


def distance(a, b):
    """Great-circle metres. Never round before applying the review cutoff."""
    x, y, u, v = map(math.radians, (*a, *b))
    return 12742017.6 * math.asin(math.sqrt(
        math.sin((x - u) / 2) ** 2 + math.cos(x) * math.cos(u) * math.sin((y - v) / 2) ** 2
    ))


def old_nearest():
    """Owner's previous workbook: metro id -> (brt name, old brt id, distance, decision)."""
    if not OLD.exists():
        return {}
    book = load_workbook(OLD, read_only=True, data_only=True)
    found = {}
    for name in book.sheetnames[:2]:
        rows = list(book[name].iter_rows(values_only=True))
        if not rows:
            continue
        header = [str(h) if h is not None else "" for h in rows[0]]
        idx = {h: i for i, h in enumerate(header)}
        for row in rows[1:]:
            mid = row[idx["شناسه مترو"]]
            if mid is None:
                continue
            found[int(mid)] = {
                "brt_name": row[idx["نزدیک‌ترین ایستگاه BRT"]],
                "brt_id": row[idx["شناسه BRT"]],
                "gap": row[idx["فاصله مستقیم (متر)"]],
                "decision": row[idx["نظر شما"]],
            }
    book.close()
    return found


def approved_rows() -> list[dict]:
    path = paths.SEED / "brt" / "transfers.csv"
    if not path.exists():
        return []
    with path.open(encoding="utf-8-sig", newline="") as fh:
        return [row for row in csv.DictReader(fh) if row.get("valid") == "1"]


def line_id_of(line) -> str:
    """BRT line id from a route number (103 -> brt-3) or an already written line id."""
    text = str(line)
    if text.startswith("brt-"):
        return text
    for row in seed.read_csv(paths.SEED / "brt" / "patterns.csv"):
        if row["number"] == text:
            return row["line_id"]
    return text


def approved_pair(metro_id, line, pair) -> bool:
    """A review row is approved only when a valid transfer names that metro and a real platform of this pair."""
    line_id = line_id_of(line)
    platforms = {p[0] for p in pair.values()}
    directions = set(pair)
    for row in approved_rows():
        if int(row["metro_id"]) != int(metro_id):
            continue
        if row.get("line_id") and row["line_id"] != line_id:
            continue
        if int(row["platform_id"]) not in platforms:
            continue
        if row.get("direction") and row["direction"] not in directions:
            continue
        return True
    return False


def generate():
    OUT.mkdir(parents=True, exist_ok=True)
    file = OUT / "Metro-BRT-v2.xlsx"
    data = paths.SEED / "brt"
    ids = {int(row["station_id"]): row for row in seed.read_csv(data / "source_map.csv")}
    patterns = {row["route_id"]: row for row in seed.read_csv(data / "patterns.csv")}
    previous = old_nearest()
    platforms = defaultdict(dict)
    with sqlite3.connect(paths.APP_DB.as_uri() + "?mode=ro", uri=True) as db:
        metro = db.execute(
            """select distinct s.id, s.name_fa, s.lat, s.lon from station s
               join route_stop t on t.station_id=s.id join route r on r.id=t.route_id
               where r.line_id like 'tehran%' and t.service=1 order by s.id"""
        ).fetchall()
        metro_lines = defaultdict(list)
        for sid, ref in db.execute(
            """select t.station_id, l.ref from route_stop t
               join route r on r.id=t.route_id join line l on l.id=r.line_id
               where r.line_id like 'tehran%' and t.service=1"""
        ):
            if ref not in metro_lines[sid]:
                metro_lines[sid].append(ref)
        names = {i: n for i, n in db.execute("select id, name_fa from station")}
        for rid, sid, name, lat, lon in db.execute(
            """select route_id, s.id, s.name_fa, s.lat, s.lon
               from route_stop t join station s on s.id=t.station_id
               where route_id like 'brt-%'"""
        ):
            route = patterns[rid]
            key = route["number"], ids[sid]["logical_id"]
            d = route["direction"]
            if d in platforms[key]:
                raise ValueError("ambiguous direction")
            platforms[key][d] = (sid, name, lat, lon, route["destination"])
    book = Workbook()
    main = book.active
    main.title = "نزدیک‌ترین"
    alt = book.create_sheet("گزینه‌های دیگر")
    columns = [
        "نام مترو", "خط مترو", "شناسه مترو", "نام ایستگاه منطقی BRT", "شماره خط BRT",
        "کد سکوی جهت B", "نام پایانه جهت B", "فاصله سکوی B", "لینک موقعیت سکوی B",
        "کد سکوی جهت R", "نام پایانه جهت R", "فاصله سکوی R", "لینک موقعیت سکوی R",
        "وضعیت تک‌جهته بودن", "اختلاف با اطلاعات قبلی", "وضعیت بررسی مالک", "توضیحات",
    ]
    for sheet in (main, alt):
        sheet.append(columns)
    pending = 0
    approved = 0
    primary = 0
    alternatives = 0
    for mid, label, x, y in metro:
        if x is None or y is None:
            continue
        choices = []
        for (line, lid), pair in platforms.items():
            ds = {d: distance((x, y), (p[2], p[3])) for d, p in pair.items()}
            nearest = min(ds, key=ds.get)
            if ds[nearest] <= CUTOFF_M:
                logical_name = pair[nearest][1]
                choices.append((ds[nearest], line, lid, logical_name, pair, ds))
        covered = set()
        for gap, line, lid, name, pair, ds in sorted(choices):
            extra = {(line, d) for d in ds if ds[d] <= CUTOFF_M} - covered
            if not extra:
                continue
            sheet = alt if covered else main
            one_way = "تک‌جهته" if set(pair) != {"B", "R"} else "دو جهته"
            prev = previous.get(mid)
            if prev is None:
                diff = "در فایل قبلی نبود"
            else:
                diff = (
                    f"قبلی: {prev['brt_name']} ({prev['brt_id']}) "
                    f"{prev['gap']} متر، نظر {prev['decision']}"
                )
            approved_here = approved_pair(mid, line, pair)
            status = "تأیید" if approved_here and not covered else "بررسی نشده"
            note = ""
            if approved_here and not covered:
                note = "اتصال تأییدشده از جدول انتقال‌ها"
                approved += 1
            else:
                pending += 1
                note = "بدون تأیید مالک وارد شبکه فعال نمی‌شود"
            row = [
                label,
                "،".join(metro_lines[mid]),
                mid,
                name,
                int(line),
            ]
            links = {}
            for d in ("B", "R"):
                if d not in ds or ds[d] > CUTOFF_M:
                    row.extend([None, None, None, None])
                    continue
                sid, _, lat, lon, end = pair[d]
                row.extend([
                    ids[sid]["source_station_code"],
                    end,
                    ds[d],
                    "نمایش",
                ])
                links[len(row)] = f"https://www.google.com/maps/search/?api=1&query={lat},{lon}"
            row.extend([one_way, diff, status, note])
            sheet.append(row)
            for col, url in links.items():
                cell = sheet.cell(sheet.max_row, col)
                cell.hyperlink = url
                cell.style = "Hyperlink"
            covered.update(extra)
            if sheet is main:
                primary += 1
            else:
                alternatives += 1
    for sheet in (main, alt):
        sheet.freeze_panes = "C2"
        sheet.auto_filter.ref = sheet.dimensions
        sheet.sheet_view.rightToLeft = True
        dv = DataValidation(type="list", formula1='"بررسی نشده,تأیید,رد"')
        sheet.add_data_validation(dv)
        dv.add(f"P2:P{max(2, sheet.max_row)}")
        for c in sheet[1]:
            sheet.column_dimensions[c.column_letter].width = 22
            c.fill = PatternFill("solid", fgColor="122E48")
            c.font = Font(name="Tahoma", bold=True, color="FFFFFF")
        for row in sheet.iter_rows(min_row=2):
            sheet.row_dimensions[row[0].row].height = 36
            for c in row:
                c.alignment = Alignment(horizontal="center", vertical="center", wrap_text=True)
                if c.column in (8, 12) and isinstance(c.value, float):
                    c.number_format = "0.00"
                if c.column in (15, 16, 17):
                    c.fill = PatternFill("solid", fgColor="FFF3C9")
    book.save(file)
    check = load_workbook(file, read_only=True)
    result = dict(
        metro=len(metro),
        primary=check.worksheets[0].max_row - 1,
        alternatives=check.worksheets[1].max_row - 1,
        approved=approved,
        pending=pending,
        path=str(file),
    )
    check.close()
    save(OUT / "route_validation.json", result)
    report = f"""# تقاطع‌های مترو و BRT
فایل: `{file}`
از {len(metro)} ایستگاه متروی دارای مختصات، {result['primary']} مورد اصلی و {result['alternatives']} گزینهٔ دیگر ثبت شد.
فاصلهٔ کروی پیش از گرد کردن حداکثر {int(CUTOFF_M)} متر است.
اتصال فعال فعلی: {approved} مورد تأییدشده (بسیج–محلاتی). نیازمند بررسی مالک: {pending}.
اتصال تأییدنشده وارد شبکه فعال نشده است.
"""
    (OUT / "TRANSFER_REPORT.md").write_text(report, encoding="utf8")
    print(result)
    return result


if __name__ == "__main__":
    generate()

"""Build the owner's BRT review from Android inputs only. Never apply decisions or overwrite a workbook."""
import argparse
import csv
from itertools import combinations
from math import asin, cos, radians, sin, sqrt
from pathlib import Path
import sqlite3

ASSETS = Path(__file__).resolve().parents[1] / "android/app/src/main/assets/database"


def distance(a, b):
    lat, lon, other, east = map(radians, (a["lat"], a["lon"], b["lat"], b["lon"]))
    return 12742000 * asin(sqrt(sin((other-lat)/2)**2 + cos(lat)*cos(other)*sin((east-lon)/2)**2))


def platforms():
    with (ASSETS / "brt_platforms.csv").open(encoding="utf-8-sig") as file:
        logical = {int(r["platform_id"]): int(r["logical_id"]) for r in csv.DictReader(file)}
    stops = {}
    with sqlite3.connect((ASSETS / "metro.db").as_uri() + "?mode=ro", uri=True) as db:
        db.row_factory = sqlite3.Row
        for row in db.execute("""select s.id,s.name_fa,s.name_en,s.lat,s.lon,l.ref,r.id route,r.name_fa heading
            from route_stop rs join station s on rs.station_id=s.id join route r on rs.route_id=r.id
            join line l on r.line_id=l.id where r.id like 'brt-%' order by l.ref,r.id,rs.seq"""):
            sid = row["id"]
            point = stops.setdefault(sid, dict(row, logical=logical[sid], routes={}))
            point["routes"][row["route"]] = row["heading"]
    if set(logical) != set(stops):
        raise ValueError("Physical stop mismatch")
    return stops


def pairs(stops):
    far, near = [], []
    for a, b in combinations(stops.values(), 2):
        same = a["logical"] == b["logical"]
        opposite = any(x[:-1] == y[:-1] and x[-1] != y[-1] for x in a["routes"] for y in b["routes"])
        if same and distance(a, b) > 50:
            far.append((a, b))
        if not same and opposite and a["name_fa"].strip() == b["name_fa"].strip() and distance(a, b) < 50:
            near.append((a, b))
    return sorted(far, key=lambda p: -distance(*p)), near


def fields(stop):
    routes = stop["routes"]
    lines = sorted({100 + int(r.split(":")[0][4:]) for r in routes})
    return [" / ".join(map(str, lines)), stop["name_fa"], stop["name_en"], stop["logical"], stop["id"],
            "\n".join(f"{r} · {d}" for r, d in routes.items()), stop["lat"], stop["lon"], "نمایش روی نشان"]


def build(path):
    from openpyxl import Workbook, load_workbook
    from openpyxl.styles import Alignment, Font, PatternFill
    from openpyxl.utils import get_column_letter
    from openpyxl.worksheet.datavalidation import DataValidation

    if path.exists():
        raise FileExistsError("Choose a new path to preserve owner decisions")
    stops = platforms()
    far, near = pairs(stops)
    book = Workbook()
    summary = book.active
    summary.title = "Summary"
    summary.sheet_view.rightToLeft = True
    summary.column_dimensions["A"].width = 38
    summary.column_dimensions["B"].width = 90
    for i, (label, text) in enumerate([
        ("MetroMax   |   بازبینی سکوهای تندرو", "خطوط ۱۰۱ تا ۱۱۰   •   بر اساس نگاشت فعلی برنامه"),
        ("تعداد سکوهای فیزیکی", len(stops)),
        ("تعداد ایستگاه‌های منطقی", len({s["logical"] for s in stops.values()})),
        ("جفت هم‌گروه بیش از ۵۰ متر", len(far)),
        ("پس از گردکردن فاصله به متر کامل", sum(round(distance(*pair)) > 50 for pair in far)),
        ("جفت نزدیک در دو گروه جدا", len(near)),
        ("معیار", "فاصلهٔ مستقیم روی کره با شعاع ۶۳۷۱ کیلومتر محاسبه شده است. این فاصله مسیر امن عبور نیست."),
        ("روش بازبینی", "لینک‌های هر دو سکو را باز کنید. ستون‌های زرد برای تصمیم و توضیح شماست. خانهٔ خالی تأیید نیست."),
        ("منبع", "android/app/src/main/assets/database/metro.db   •   brt_platforms.csv"),
        ("محدوده", "تمام جفت‌های هر گروه بررسی شده‌اند. سکوهای مشترک در فهرست کامل فقط یک ردیف دارند."),
    ], 1):
        summary.append([label, text])
        summary.row_dimensions[i].height = 40
        for cell in summary[i]:
            cell.font = Font(name="Tahoma", size=11, bold=i == 1 or cell.column == 1,
                             color="FFFFFF" if i == 1 else "143854")
            cell.fill = PatternFill("solid", fgColor="134761" if i == 1 else ("E7F5F4" if i % 2 == 0 else "F3F7FA"))
            cell.alignment = Alignment(horizontal="right", vertical="center", wrap_text=True)
    titles = ["خط", "نام فارسی", "نام انگلیسی", "شناسه منطقی", "شناسه سکو", "جهت", "عرض جغرافیایی", "طول جغرافیایی", "نشان"]
    widths = [15, 29, 32, 18, 16, 48, 19, 19, 20]
    for title, pairs_list in [("Grouped_Over_50m", far), ("Nearby_Ungrouped", near),
                              ("All_Platforms", [(s, None) for s in stops.values()])]:
        sheet = book.create_sheet(title)
        sheet.sheet_view.rightToLeft = True
        sheet.sheet_view.zoomScale = 85
        sheet.freeze_panes = "C2"
        paired = title != "All_Platforms"
        headers = [name + tag for tag in ([" ۱", " ۲"] if paired else [""]) for name in titles]
        sizes = widths * (2 if paired else 1)
        if paired:
            headers.extend(["فاصله مستقیم (متر)", "گروه‌بندی", "علت بررسی", "تصمیم مالک", "توضیحات مالک"])
            sizes.extend([23, 18, 44, 24, 50])
        sheet.append(headers)
        sheet.row_dimensions[1].height = 34
        for col, width in enumerate(sizes, 1):
            sheet.column_dimensions[get_column_letter(col)].width = width
        for i, (a, b) in enumerate(pairs_list, 2):
            row = fields(a)
            if b:
                same = a["logical"] == b["logical"]
                reason = "فاصلهٔ مستقیم بیش از ۵۰ متر" if same else "نام یکسان، جهت مخالف، فاصله کمتر از ۵۰ متر"
                row += fields(b) + [distance(a, b), "هم‌گروه" if same else "جدا", reason, None, None]
            sheet.append(row)
            sheet.row_dimensions[i].height = 44
            for col, point in [(9, a), (18, b)]:
                if point:
                    sheet.cell(i, col).hyperlink = f"https://neshan.org/maps/#c{point['lat']}-{point['lon']}-18z-0p"
        for row in sheet:
            for c in row:
                header = c.row == 1
                color = "104565" if c.column <= 9 else "006B67"
                bg = "FFF2C8" if c.column >= 22 else ("EAF4F7" if c.row % 2 == 0 else "FFFFFF")
                c.fill = PatternFill("solid", fgColor=color if header else bg)
                c.font = Font(name="Tahoma", size=10, bold=header, underline="single" if c.hyperlink else None,
                              color="FFFFFF" if header else ("006BB0" if c.hyperlink else "163747"))
                c.alignment = Alignment(horizontal="center", vertical="center", wrap_text=True)
                if c.column in (7, 8, 16, 17):
                    c.number_format = "0.0000000"
                if c.column == 19:
                    c.number_format = "0.00"
        sheet.auto_filter.ref = sheet.dimensions
        if paired:
            choices = DataValidation(type="list", formula1='"حفظ گروه‌بندی,ادغام,تفکیک,نیازمند بررسی"', allow_blank=True)
            sheet.add_data_validation(choices)
            choices.add(f"V2:V{max(2, sheet.max_row)}")
    for sheet in book:
        sheet.sheet_view.showGridLines = False
    with path.open("xb") as target:
        book.save(target)
    result = load_workbook(path)
    for sheet, count in zip(result.worksheets[1:], (len(far), len(near), len(stops))):
        assert sheet.max_row == count + 1 and sheet.auto_filter.ref and sheet.freeze_panes == "C2"
        for row in list(sheet.rows)[1:]:
            assert row[8].hyperlink and (len(row) == 9 or (row[17].hyperlink and row[21].value is row[22].value is None))
    print("verified", len(far), len(near), len(stops))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("output", type=Path)
    build(parser.parse_args().output)

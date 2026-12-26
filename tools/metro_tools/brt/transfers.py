"""Generate a separate non-routing review workbook. Never overwrite owner edits."""
from collections import defaultdict
from datetime import datetime
import math
import sqlite3

from openpyxl import Workbook, load_workbook
from openpyxl.styles import Font, PatternFill, Alignment
from openpyxl.worksheet.datavalidation import DataValidation

from .. import paths, seed
from .directional import QA, save


def distance(a, b):
    """Great-circle metres. Never round before applying the review cutoff."""
    x,y,u,v = map(math.radians, (*a,*b))
    return 12742017.6*math.asin(math.sqrt(math.sin((x-u)/2)**2 +
        math.cos(x)*math.cos(u)*math.sin((y-v)/2)**2))


def generate():
    out = QA/'04-routing'
    out.mkdir(exist_ok=True)
    file = out/'Metro-BRT-v2.xlsx'
    if file.exists():
        file = out/('Metro-BRT-v2-'+datetime.now().strftime('%Y%m%d-%H%M%S-%f')+'.xlsx')
    data = paths.SEED/'brt'
    ids = {int(row['station_id']):row for row in seed.read_csv(data/'source_map.csv')}
    routes = {row['route_id']:row for row in seed.read_csv(data/'patterns.csv')}
    platforms = defaultdict(dict)
    counts = defaultdict(int)
    with sqlite3.connect(paths.APP_DB.as_uri()+'?mode=ro', uri=True) as db:
        metro = db.execute("""select distinct s.id,s.name_fa,s.lat,s.lon from station s
            join route_stop t on t.station_id=s.id join route r on r.id=t.route_id
            where r.line_id like 'tehran%' and t.service=1 order by s.id""").fetchall()
        for rid,sid,name,lat,lon in db.execute("""select route_id,s.id,s.name_fa,s.lat,s.lon
                from route_stop t join station s on s.id=t.station_id where route_id like 'brt-%'"""):
            route = routes[rid]
            key = route['number'], ids[sid]['logical_id']
            d = route['direction']
            if d in platforms[key]:
                raise ValueError('ambiguous direction')
            platforms[key][d] = (sid,name,lat,lon,route['destination'])
            counts[rid] += 1
    assert len(counts)==20 and sum(counts.values())==438 and len(ids)==435 and metro
    book = Workbook()
    main = book.active
    main.title = 'نزدیک‌ترین'
    alt = book.create_sheet('گزینه‌های دیگر')
    columns = ['شناسه مترو','مترو','خط','شناسه منطقی','ایستگاه','فاصله مستقیم (متر)']
    for d in ['B','R']:
        columns.extend([d+' کد سکو',d+' فاصله (متر)',d+' پایانه',d+' نقشه'])
    columns.extend(['دسترسی پیاده','نظر مالک','یادداشت','علت انتخاب'])
    for sheet in [main,alt]:
        sheet.append(columns)
    for mid,label,x,y in metro:
        if x is None or y is None:
            continue
        choices = []
        for (line,lid), pair in platforms.items():
            ds = {d:distance((x,y),(p[2],p[3])) for d,p in pair.items()}
            nearest = min(ds,key=ds.get)
            if ds[nearest] <= 600:
                choices.append((ds[nearest],line,lid,pair[nearest][1],pair,ds))
        covered = set()
        for gap,line,lid,name,pair,ds in sorted(choices):
            extra = {(line,d) for d in ds if ds[d]<=600} - covered
            if not extra:
                continue
            sheet = alt if covered else main
            row = [mid,label,int(line),int(lid),name,gap]
            links = {}
            for d in ['B','R']:
                if d not in ds or ds[d]>600:
                    row.extend([None]*4)
                    continue
                sid,_,lat,lon,end = pair[d]
                row.extend([ids[sid]['source_station_code'],ds[d],end,'نمایش'])
                links[len(row)] = f'https://www.google.com/maps/search/?api=1&query={lat},{lon}'
            note = 'تأیید قبلی در سطح ایستگاه، بررسی دسترسی سکوها لازم است' if mid==142 and line=='103' and any(p[0] in (105429,105427) for p in pair.values()) else None
            row.extend(['نامشخص','بررسی نشده',note,'خط یا جهت دیگر' if covered else 'کمترین فاصله'])
            sheet.append(row)
            for col,url in links.items():
                cell = sheet.cell(sheet.max_row,col)
                cell.hyperlink = url
                cell.style = 'Hyperlink'
            covered.update(extra)
    for sheet in [main,alt]:
        sheet.freeze_panes='C2'
        sheet.auto_filter.ref=sheet.dimensions
        sheet.sheet_view.rightToLeft=True
        dv=DataValidation(type='list',formula1='"بررسی نشده,تأیید,رد"')
        sheet.add_data_validation(dv)
        dv.add(f'P2:P{max(2,sheet.max_row)}')
        for c in sheet[1]:
            sheet.column_dimensions[c.column_letter].width = 38 if c.column in (2,5,9,13,17) else 19
            c.fill=PatternFill('solid',fgColor='122E48')
            c.font=Font(name='Tahoma',bold=True,color='FFFFFF')
        for row in sheet.iter_rows(min_row=2):
            sheet.row_dimensions[row[0].row].height=40
            for c in row:
                c.alignment=Alignment(horizontal='center',vertical='center',wrap_text=True)
                if c.column in (6,8,12):
                    c.number_format='0.00'
                if c.column in (15,16,17):
                    c.fill=PatternFill('solid',fgColor='FFF3C9')
    book.save(file)
    check=load_workbook(file,read_only=True)
    result=dict(routes=dict(counts),metro=len(metro),primary=check.worksheets[0].max_row-1,
                alternatives=check.worksheets[1].max_row-1)
    check.close()
    save(out/'route_validation.json',result)
    report = f"""# بررسی دسترسی
از {len(metro)} ایستگاه، {result['primary']} مورد اصلی و {result['alternatives']} گزینهٔ دیگر ثبت شد.
فاصلهٔ کروی پیش از گرد کردن حداکثر ۶۰۰ متر است. خانهٔ خالی یعنی سکوی هم‌گروه در محدوده موجود نیست.
وجود پل، نرده یا دسترسی واقعی از مختصات قابل تشخیص نیست. این فایل هیچ اتصال جدیدی در برنامه فعال نمی‌کند.
"""
    (out/'TRANSFER_REPORT.md').write_text(report,encoding='utf8')
    print(result)


if __name__ == '__main__':
    generate()

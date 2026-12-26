"""Read the owner workbook without evaluating description formulas or changing the seed."""
from pathlib import Path
import csv
import hashlib
import json
import math
from collections import Counter
import openpyxl

ROOT = Path(__file__).resolve().parents[3]
BOOK = ROOT / 'data/BRT_and_BUS_Tehran/emulator_buseta_data_merged.xlsx'
QA = ROOT / 'work/brt-directional-rebuild'
OUT = QA / '01-source'
LINES = {str(n) for n in range(101, 111)}
VERSION = '1.0'


def write(path, fields, rows):
    with path.open('w', encoding='utf-8-sig', newline='') as f:
        writer = csv.writer(f)
        writer.writerow(fields.split())
        writer.writerows(rows)


def save(path, data):
    path.write_text(json.dumps(data, ensure_ascii=False, indent=2), encoding='utf8')


def meters(p, q):
    return math.hypot((p[0]-q[0])*110540*math.cos(math.radians((p[1]+q[1])/2)), (p[1]-q[1])*110540)


def project(p, shape):
    """Return distance, segment and fraction along the nearest segment in local metric space."""
    scale = math.cos(math.radians(p[1]))
    def on(i):
        a,b = shape[i:i+2]
        dx,dy = (b[0]-a[0])*scale,b[1]-a[1]
        x,y = (p[0]-a[0])*scale,p[1]-a[1]
        t = min(1., max(0., (dx*x+dy*y)/(dx*dx+dy*dy or 1)))
        return 110540*math.hypot(x-t*dx,y-t*dy),i,t
    return min(map(on, range(len(shape)-1)))


def valid(point):
    return 50 < point[0] < 53 and 34 < point[1] < 37


def read(book=BOOK):
    wb = openpyxl.load_workbook(book, read_only=True, data_only=True)
    try:
        stations, routes, stops = [list(wb[name].values)[1:] for name in ('ایستگاه‌ها','خطوط','ایستگاه_خط')]
    finally:
        wb.close()
    selected = [r for r in routes if str(r[1]) in LINES]
    by_route = {str(r[0]):r for r in selected}
    if len(by_route)!=len(selected) or Counter((str(r[1]),r[2]) for r in selected)!=Counter((l,d) for l in LINES for d in 'BR'):
        raise ValueError('duplicate or absent route')
    members = [r for r in stops if str(r[1]) in by_route or str(r[2]) in LINES]
    codes = {str(r[6]) for r in members}
    source = [s for s in stations if str(s[0]) in codes]
    ref = {str(s[0]):s for s in source}
    if len(ref)!=len(source) or set(ref)!=codes:
        raise ValueError('duplicate or unresolved station code')
    points = {k:(float(v[4]),float(v[3])) for k,v in ref.items()}
    if not all(valid(p) for p in points.values()) or not all(str(s[1] or '').strip() for s in source):
        raise ValueError('invalid station coordinates/name')
    groups = {k:[] for k in by_route}
    for r in members:
        key = str(r[1])
        if key not in groups or r[2:6]!=by_route[key][1:5]:
            raise ValueError(f'route mismatch {key}')
        groups[key].append(r)
    shapes = {}
    for key, group in groups.items():
        group.sort(key=lambda s:int(s[8]))
        if not group or [int(r[8]) for r in group]!=list(range(1,len(group)+1)):
            raise ValueError(f'bad sequence {key}')
        shapes[key] = [tuple(map(float,p.split(','))) for p in by_route[key][6].rstrip(';').split(';')]
        if len(shapes[key])<2 or not all(len(p)==2 and valid(p) for p in shapes[key]):
            raise ValueError(f'bad geometry {key}')
    return ref, points, by_route, groups, shapes, [len(stations),len(routes),len(stops)]


def audit(out=OUT):
    ref, points, routes, groups, shapes, totals = read()
    out.mkdir(parents=True, exist_ok=True)
    write(out/'stations.csv','code name address lat lon',ref.values())
    write(out/'routes.csv','source_id line direction origin destination type coordinates',routes.values())
    write(out/'route_stops.csv','id source_id line direction origin destination code name sequence last',
          (s for group in groups.values() for s in group))
    features, rows, summary, flags = [], [], [], []
    for key, group in groups.items():
        route, shape = routes[key], shapes[key]
        features.append(dict(type='Feature',properties=dict(route=key,line=route[1],direction=route[2]),
                             geometry=dict(type='LineString',coordinates=shape)))
        previous = -1
        seen = set()
        distances = []
        for i,s in enumerate(group):
            code = str(s[6])
            p = points[code]
            d,j,t = project(p,shape)
            distances.append(d)
            gap = meters(p,points[str(group[i-1][6])]) if i else 0
            notes = []
            if not s[7] or s[7]!=ref[code][1]: notes.append('name')
            if code in seen: notes.append('repeat')
            if j+t < previous: notes.append('order')
            if gap>2500 or (i and gap<30): notes.append('spacing')
            if d>50: notes.append('offset')
            if bool(s[9])!=(i==len(group)-1): notes.append('last_flag')
            if i in (0,len(group)-1) and (len(str(s[7]))>25 or '  ' in str(s[7])): notes.append('terminal_name')
            if notes: flags.append([key,i+1,code,notes])
            rows.append([key,i+1,code,d,j,t,gap,' '.join(notes)])
            previous = j+t
            seen.add(code)
        jumps = [i for i in range(len(shape)-1) if meters(shape[i],shape[i+1])>500]
        summary.append(dict(line=route[1],direction=route[2],id=key,stops=len(group),points=len(shape),
                            start=meters(shape[0],points[str(group[0][6])]),end=meters(shape[-1],points[str(group[-1][6])]),
                            max_offset=max(distances),jumps=jumps))
    save(out/'shapes.geojson',dict(type='FeatureCollection',features=features))
    write(out/'projection.csv','route seq code distance_m segment fraction gap_m flags',rows)
    save(out/'source_manifest.json',dict(sha256=hashlib.sha256(BOOK.read_bytes()).hexdigest(),version=VERSION,
                                       totals=totals,stations=len(ref),routes=len(routes),stops=len(rows)))
    save(out/'validation.json',dict(routes=summary,review=flags))
    counts = Counter(n for row in flags for n in row[-1])
    lines = ['# بررسی منبع','فاصله‌ها بر حسب متر است. موارد علامت‌خورده نیازمند بررسی‌اند. هندسه و نام خام تغییر نکرده‌اند.',
             str(dict(counts)),'','خط | جهت | توقف | نقطه | فاصله ابتدا | فاصله انتها | بیشترین فاصله از مسیر | قطعات بالای ۵۰۰ متر',
             '---|---|---|---|---|---|---|---']
    for a in summary:
        lines.append('{line} | {direction} | {stops} | {points} | {start:.2f} | {end:.2f} | {max_offset:.2f} | '.format(**a)+str(len(a['jumps'])))
    (out/'SOURCE_AUDIT.md').write_text('\n'.join(lines),encoding='utf8')
    print(len(ref),len(routes),len(rows),counts)


if __name__ == '__main__':
    audit()

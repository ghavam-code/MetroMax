"""Build a directional BRT seed in staging. No old coordinate or station identity is inherited."""
from collections import defaultdict
from pathlib import Path
import re
from .directional import read, write, project, meters, QA
from ..seed import read_csv

# Verified workbook route ids by corridor and destination, not by arithmetic or suffix.
# The first item is the old internal line id, then B, R.
CORRIDORS = [
    ('brt-1','506478373919','506478373859'), # Azadi - Tehranpars
    ('brt-2','509104350691','509104350723'), # Azadi - Khavaran
    ('brt-3','552084060931','552084060911'), # Elm-o Sanat - Khavaran
    ('brt-4','553042059331','553042059311'), # Afshar - South
    ('brt-5','454012138643','454012138223'), # Elm-o Sanat - Beyhaghi
    ('brt-6','547094041571','547094041563'), # Afshar - Laleh
    ('brt-7','554066875271','554066875283'), # Tajrish - Moein
    ('brt-8','552058919299','552058919295'), # South - Khavaran
    ('brt-9','542173290039','542173290059'), # Laleh - Javanmard
    ('brt-10','526010692959','526010693043'), # Azadegan - University
]
PREFIX = 100000
REPORT = QA/'02-database'


def norm(text):
    return re.sub(r'[\s‌()]+','',text.replace('ي','ی').replace('ك','ک'))


def logical_groups(ids, names, points, groups):
    """Only group labels for search within a corridor with reciprocal neighbours."""
    result = ids.copy()
    for _, b, r in CORRIDORS:
        a, z = [[str(s[6]) for s in groups[key]] for key in (b, r)]
        left, right = [[norm(names[c]) for c in seq] for seq in (a, z)]
        for i, label in enumerate(left):
            if not label or left.count(label) != 1 or right.count(label) != 1:
                continue
            j = right.index(label)
            if not any(0 <= i+n < len(a) and 0 <= j-n < len(z) and
                       left[i+n] == right[j-n] for n in (-1, 1)):
                continue
            x, y = a[i], z[j]
            if meters(points[x], points[y]) <= 120 and result[x]==ids[x] and result[y]==ids[y]:
                result[x] = result[y] = min(ids[x], ids[y])
    return result


def build(old: Path, target: Path):
    ref,points,routes,groups,shapes,_=read()
    target.mkdir(parents=True,exist_ok=True)
    REPORT.mkdir(parents=True,exist_ok=True)
    ids={key:PREFIX+int(key) for key in ref}
    if len(set(ids.values()))!=len(ref): raise ValueError('source collision')
    prior={r['id']:r for r in read_csv(old/'stations.csv')}
    old_lines={r['id']:r for r in read_csv(old/'lines.csv')}
    labels=defaultdict(set)
    legacy=defaultdict(set)
    for r in read_csv(old/'route_stops.csv'):
        legacy[r['station_id']].add(r['route_id'].split(':')[0])
    for s in prior.values():
        if s['name_en']:labels[norm(s['name_fa'])].add(s['name_en'])
    english={r['fa']:r['en'] for r in read_csv(Path(__file__).with_name('english.csv'))}
    def en(name):
        options=labels[norm(name)]
        return next(iter(options)) if len(options)==1 else english.get(name,'')
    ls,rs,ss,geo,pattern=[],[],[],[],[]
    memberships=defaultdict(list)
    names={code:s[1] for code,s in ref.items()}
    for line,b,r in CORRIDORS:
        prev=old_lines[line]
        number=str(routes[b][1])
        ls.append((line,'BRT'+number,prev['network'],'BRT '+number.translate(str.maketrans('0123456789','۰۱۲۳۴۵۶۷۸۹')),'BRT '+number,prev['color']))
        for key,direction in [(b,'B'),(r,'R')]:
            _,num,d,origin,end,*_=routes[key]
            if str(num)!=number or d!=direction: raise ValueError(key)
            rid=f'{line}:{d}'
            pattern.append((line,num,d,key,rid,origin,end))
            rs.append((rid,line,'','به سمت '+end,'towards '+en(end) if en(end) else ''))
            group=groups[key]
            shape=shapes[key]
            for i,s in enumerate(group):
                code=str(s[6])
                if i==0 and norm(names[code])==norm(origin+end):names[code]=origin
                memberships[code].append((line,key,d))
                ss.append((rid,i,ids[code]))
                if not i:continue
                last=str(group[i-1][6])
                _,start,_=project(points[last],shape)
                _,stop,_=project(points[code],shape)
                a,z=ids[last],ids[code]
                segment=shape[start+1:stop+1]
                if a>z: a,z,segment=z,a,segment[::-1]
                geo.extend((line,a,z,n,lat,lon) for n,(lon,lat) in enumerate(segment))
    write(target/'lines.csv','id ref network name_fa name_en color',ls)
    write(target/'routes.csv','id line_id osm_id name_fa name_en',rs)
    write(target/'route_stops.csv','route_id seq station_id',ss)
    write(target/'geo_tracks.csv','line_id station_a station_b seq lat lon',geo)
    write(target/'stations.csv','id name_fa name_en lat lon underground osm_ids',
          [(ids[c],names[c],en(names[c]),ref[c][3],ref[c][4],0,'') for c in sorted(ids,key=int)])
    from .approved import apply_groups
    logical=logical_groups(ids,names,points,groups)
    for row in apply_groups(dict(code=c,station_id=ids[c],logical_id=logical[c]) for c in ids):
        logical[row["code"]] = int(row["logical_id"])
    write(target/'source_map.csv','source_station_code station_id logical_id',[(c,ids[c],logical[c]) for c in sorted(ids,key=int)])
    write(target/'patterns.csv','line_id number direction source_id route_id origin destination',pattern)
    write(REPORT/'route_mapping.csv','line_id number direction source_id route_id origin destination',pattern)
    mapping=[]
    for oid,s in prior.items():
        matches=[]
        for code,links in memberships.items():
            for line,key,d in links:
                if line not in legacy[oid] or norm(names[code])!=norm(s['name_fa']): continue
                gap=meters(points[code],(float(s['lon']),float(s['lat']))) if s['lon'] and s['lat'] else None
                matches.append((code,key,d,gap))
        if not matches:
            mapping.append([oid,s['name_fa'],s['name_en'],'','','','','','none','no proven platform','UNMATCHED'])
        for c,key,d,gap in matches:
            mapping.append([oid,s['name_fa'],s['name_en'],c,ids[c],logical[c],key,d,'review',
                            f'same line and label; distance_m={gap}','AMBIGUOUS'])
    for c,links in memberships.items():
        for _,key,d in links:
            mapping.append(['','','',c,ids[c],logical[c],key,d,'source','independent platform','NEW_STOP'])
    fields='old_station_id old_name_fa old_name_en source_station_code new_station_id new_logical_station_id route_id direction match_confidence match_reason migration_status'
    write(REPORT/'station_mapping.csv',fields,mapping)
    write(REPORT/'unmatched.csv',fields,[row for row in mapping if row[0]])
    return ids

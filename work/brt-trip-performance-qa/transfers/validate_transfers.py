"""Run from repository root with Python and openpyxl. Never write the workbook or database."""
import csv
import math
import sqlite3
from pathlib import Path
from collections import Counter, defaultdict
from openpyxl import load_workbook

OUT = Path(__file__).parent
DB = Path("android/app/src/main/assets/database/metro.db")
BOOK = Path("work/Metro-BRT.xlsx")


def distance(a,b):
    k = 110540.0
    return math.hypot((b[1]-a[1])*k*math.cos(math.radians((a[0]+b[0])/2)),(b[0]-a[0])*k)


def write(name, columns, rows):
    with (OUT/name).open("w",encoding="utf-8-sig",newline="") as stream:
        writer=csv.writer(stream)
        writer.writerow(columns.split())
        writer.writerows(rows)


def main():
    book=load_workbook(BOOK,read_only=True)
    sheets={s.title:list(s.values) for s in book}
    book.close()
    assert len(sheets)==4 and sheets["راهنما"]
    db=sqlite3.connect(DB.resolve().as_uri()+"?mode=ro&immutable=1",uri=True)
    lines=defaultdict(set)
    coords={}
    names={}
    for i,name,x,y,line,ref in db.execute("""select distinct s.id,s.name_fa,s.lat,s.lon,l.id,l.ref
      from station s join route_stop t on t.station_id=s.id join route r on t.route_id=r.id
      join line l on l.id=r.line_id where t.service=1 and s.active=1 and l.active=1
      and (l.id like 'tehran-%' or l.id like 'karaj-%' or l.id like 'brt-%')"""):
        lines[i].add(ref)
        names[i]=name
        coords[i]=(x,y)
    db.close()
    bus={i for i in lines if any(l.startswith("BRT") for l in lines[i])}
    missing={i for i in bus if None in coords[i]}
    expected={}
    for m in set(lines)-bus:
        if None in coords[m]: continue
        for b in bus-missing:
            d=distance(coords[m],coords[b])
            if d<=600: expected[m,b]=d
    found=set()
    errors=[]
    candidates=[]
    statuses=Counter()
    for tab in ["تا ۴۵۰ متر","بررسی تکمیلی"]:
        for n,r in enumerate(sheets[tab][1:],2):
            _,mn,ml,bn,bl,rounded,_,state,note,m,b,*points=r
            key=(m,b)
            statuses[state]+=1
            issues=[]
            if key in found: issues.append("duplicate")
            found.add(key)
            d=expected.get(key)
            if d is None: issues.append("removed_or_outside")
            else:
                if (d<=450)!=(tab=="تا ۴۵۰ متر"):issues.append("bucket")
                if abs(d-rounded)>0.050001:issues.append("distance")
                for i,label,refs,xy in [(m,mn,ml,points[:2]),(b,bn,bl,points[2:])]:
                    if label!=names[i]:issues.append(f"name_{i}")
                    if set(str(refs).replace(" ","").split(","))!={x.removeprefix("BRT") for x in lines[i]}:issues.append(f"lines_{i}")
                    if any(abs(a-c)>0.00000051 for a,c in zip(xy,coords[i])):issues.append(f"coordinates_{i}")
            for issue in issues: errors.append((tab,n,m,b,issue))
            # Owner comments stay private. Preserve their location, never infer approval.
            safe=state if state in ("بررسی نشده","رد","تأیید","فقط یک جهت","نیاز به بازدید") else "review_original"
            candidates.append((tab,n,m,b,ml,bl,rounded,d,safe,bool(note),len(issues)))
    for m,b in sorted(expected.keys()-found):errors.append(("",0,m,b,"new"))
    seen=set()
    for n,(i,name,line,status) in enumerate(sheets["بدون مختصات"][1:],2):
        if i not in missing or name!=names.get(i) or set(str(line).split(","))!=lines[i] or i in seen or not status:
            errors.append(("بدون مختصات",n,"",i,"check_missing"))
        seen.add(i)
    for i in sorted(missing-seen):errors.append(("",0,"",i,"new_missing"))
    write("candidates.csv","sheet row metro brt metro_lines brt_lines displayed_m distance_m review has_note issues",candidates)
    write("missing_coordinates.csv","id station lines",[(i,names[i],",".join(sorted(lines[i]))) for i in sorted(missing)])
    write("discrepancies.csv","sheet row metro brt issue",errors)
    print(len(expected),sum(d<=450 for d in expected.values()),len(missing),len(errors),statuses.get("بررسی نشده",0))
    if errors: raise SystemExit(1)


if __name__=="__main__":
    main()

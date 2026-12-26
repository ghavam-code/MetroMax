"""Rehearse on private database copies, preserving production and every non-BRT row."""
import sqlite3
import tempfile
from pathlib import Path
from .platforms import build, REPORT
from .directional import read, save
from .. import paths, app_export, seed


def verify(db, ids):
    _,_,routes,groups,_,_=read()
    assert db.execute('pragma integrity_check').fetchone()[0]=='ok'
    assert not db.execute('pragma foreign_key_check').fetchall()
    assert db.execute("select count(*) from route where line_id like 'brt-%'").fetchone()[0]==len(routes)
    assert db.execute("select count(distinct station_id) from route_stop where route_id like 'brt-%'").fetchone()[0]==len(ids)
    for row in seed.read_csv(REPORT/'route_mapping.csv'):
        actual=[x[0] for x in db.execute('select station_id from route_stop where route_id=? order by seq',(row['route_id'],))]
        assert actual==[ids[str(s[6])] for s in groups[row['source_id']]]


def run():
    work=Path(tempfile.mkdtemp(prefix='MM-directional-'))
    (REPORT.parent/'logs'/'private-stage.txt').write_text(str(work),encoding='utf8')
    target=work/'seed'/'brt'
    old=paths.SEED/'brt'
    known = {row["source_station_code"]:int(row["station_id"]) for row in seed.read_csv(old/"source_map.csv")}
    ids=build(old/"legacy" if known else old,target)
    if known and known != ids:
        raise ValueError("review changes to source codes before migration")
    with sqlite3.connect(paths.MASTER_DB.as_uri()+'?mode=ro',uri=True) as src,sqlite3.connect(work/'master.db') as master:
        src.backup(master)
        master.row_factory=sqlite3.Row
        if not known and any(master.execute('select 1 from station where id=?',(i,)).fetchone() for i in ids.values()):
            raise ValueError('reserved ids already in use')
        for _ in range(2):
            seed.load_seed(master,target.parent,brt_only=True)
            verify(master,ids)
        app_export.build(master,work/'metro.db',work/'metro.meta.json')
    with sqlite3.connect(work/'metro.db',uri=True) as db:
        verify(db,ids)
        db.execute('attach database ? as old',(paths.APP_DB.as_uri()+'?mode=ro',))
        diff={}
        for table,where in dict(station='id<5001',line="id not like 'brt-%'",route="line_id not like 'brt-%'",
                route_stop="route_id not like 'brt-%'",geo_track="line_id not like 'brt-%'",tt_pattern='1',
                tt_pattern_stop='1',tt_trip='1',cell_station='1',neighbor_station='1',track_bend='1',
                line_time="line_id not like 'brt-%'").items():
            def rows(schema):
                return set(db.execute(f'select * from {schema}.{table} where {where}'))
            diff[table]=len(rows('old')^rows('main'))
        save(REPORT/'database_diff.json',diff)
        print(diff)
        if any(diff.values()):raise ValueError('non-BRT differences')
        print('validated',len(ids),'platforms')


if __name__=='__main__':
    run()

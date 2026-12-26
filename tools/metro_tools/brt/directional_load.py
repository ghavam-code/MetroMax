"""Only replace bus routes in a development copy. Never rebuild metro timetables here."""
from .layout import layout
from ..seed import read_csv, transaction


def install_tracks(conn, tracks):
    """Replace only the directional bus courses, never metro geometry."""
    if not tracks or any(not t["line_id"].startswith("brt-") for t in tracks):
        raise ValueError("invalid bus tracks")
    conn.execute("delete from geo_track where line_id like 'brt-%'")
    conn.executemany("insert into geo_track(line_id,station_a,station_b,seq,lat,lon) values(:line_id,:station_a,:station_b,:seq,:lat,:lon)",tracks)


def replace_bus(conn, folder):
    stations,lines,routes,stops,tracks=[read_csv(folder/(name+'.csv')) for name in
                                        ('stations','lines','routes','route_stops','geo_tracks')]
    if not stations or not stops or not routes or not tracks:raise ValueError('missing directional seed')
    if {r['id'] for r in lines}!={r[0] for r in conn.execute("select id from line where id like 'brt-%'")}:
        raise ValueError('line identity changed')
    if any(not r['id'].startswith('brt-') for r in routes):raise ValueError('not bus routes')
    if any(int(r['id'])<100000 for r in stations):raise ValueError('not reserved ids')
    with transaction(conn):
        conn.execute("delete from geo_track where line_id like 'brt-%'")
        conn.execute("delete from route_stop where route_id in (select id from route where line_id like 'brt-%')")
        conn.execute("delete from route where line_id like 'brt-%'")
        conn.executemany("update line set ref=:ref,name_fa=:name_fa,name_en=:name_en where id=:id",lines)
        conn.executemany("""insert into station(id,name_fa,name_en,lat,lon,underground,surface)
            values(:id,:name_fa,:name_en,:lat,:lon,0,1)
            on conflict(id) do update set name_fa=excluded.name_fa,name_en=excluded.name_en,lat=excluded.lat,lon=excluded.lon""",stations)
        conn.executemany("insert into route(id,line_id,name_fa,name_en) values(:id,:line_id,:name_fa,:name_en)",routes)
        conn.executemany("insert into route_stop(route_id,seq,station_id,service,surface) values(:route_id,:seq,:station_id,1,1)",stops)
        install_tracks(conn,tracks)
    layout(conn)
    return dict(stations=len(stations),routes=len(routes),stops=len(stops))

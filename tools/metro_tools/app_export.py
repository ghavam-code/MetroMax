"""Build the read-only reference database that ships inside the APK.

The table layout is taken from the schema JSON that Room exports at compile time
(android/app/schemas/...). Using Room's own CREATE statements guarantees the
prepackaged file passes Room's schema validation, and keeps the Kotlin entities
as the single definition of the app-side tables.
"""

import json
import sqlite3
import time
from pathlib import Path
from typing import Callable

from . import paths

# One provider per app table: a SELECT on the master DB whose column names match
# the Room entity's columnName values. Adding an entity => add a provider here.
PROVIDERS: dict[str, str] = {
    "line": "SELECT id, ref, name_fa, name_en, color, network, active FROM line ORDER BY id",
    # A BRT stop no route uses any more (dropped from the guide; ids are never reused) is left out.
    "station": """SELECT id, name_fa, name_en, lat, lon, underground, map_x, map_y, surface, active FROM station
                  WHERE id < 5001 OR id IN (SELECT station_id FROM route_stop) ORDER BY id""",
    "route": "SELECT id, line_id, name_fa, name_en FROM route ORDER BY id",
    "route_stop": "SELECT route_id, seq, station_id, service, surface FROM route_stop ORDER BY route_id, seq",
    "tt_pattern": "SELECT id, route_id, day_type, express FROM tt_pattern ORDER BY id",
    "tt_pattern_stop": "SELECT pattern_id, seq, station_id, offset_s FROM tt_pattern_stop ORDER BY pattern_id, seq",
    "tt_trip": "SELECT pattern_id, trip_no, start_s FROM tt_trip ORDER BY pattern_id, start_s",
    "line_time": "SELECT line_id, hop_s, headway_day_s, headway_night_s, first_s, last_s FROM line_time ORDER BY line_id",
    "geo_track": "SELECT line_id, station_a, station_b, seq, lat, lon FROM geo_track ORDER BY line_id, station_a, station_b, seq",
    "track_bend": "SELECT line_id, station_a, station_b, seq, x, y FROM track_bend ORDER BY line_id, station_a, station_b, seq",
    # p = probability of the station given this cell, among verified stations only.
    "cell_station": """
        SELECT mcc, mnc, rat, cid, station_id,
               weight / SUM(weight) OVER (PARTITION BY mcc, mnc, rat, cid) AS p,
               samples, line_id, route_id
        FROM cell_station WHERE status = 'verified'""",
    "neighbor_station": """
        SELECT mcc, mnc, rat, arfcn, pci, station_id,
               weight / SUM(weight) OVER (PARTITION BY mcc, mnc, rat, arfcn, pci) AS p,
               samples
        FROM neighbor_station WHERE status = 'verified'""",
}


def latest_room_schema(schema_dir: Path = paths.ROOM_SCHEMAS) -> dict:
    files = sorted(schema_dir.glob("*.json"), key=lambda p: int(p.stem))
    if not files:
        raise FileNotFoundError(f"no Room schema in {schema_dir}; build the Android app once first")
    return json.loads(files[-1].read_text(encoding="utf-8"))["database"]


def build(master: sqlite3.Connection, out_db: Path = paths.APP_DB, meta_file: Path = paths.APP_DB_META,
          schema: dict | None = None, clock: Callable[[], float] = time.time) -> dict:
    schema = schema or latest_room_schema()
    data_version = int(clock())
    out_db.parent.mkdir(parents=True, exist_ok=True)
    tmp = out_db.with_suffix(".tmp")
    tmp.unlink(missing_ok=True)

    counts: dict[str, int] = {}
    out = sqlite3.connect(tmp)
    try:
        for entity in schema["entities"]:
            table = entity["tableName"]
            out.execute(entity["createSql"].replace("${TABLE_NAME}", table))
            for index in entity.get("indices", []):
                out.execute(index["createSql"].replace("${TABLE_NAME}", table))
        for query in schema.get("setupQueries", []):
            out.execute(query)

        for entity in schema["entities"]:
            table = entity["tableName"]
            columns = [f["columnName"] for f in entity["fields"]]
            if table == "meta":
                continue
            if table not in PROVIDERS:
                raise KeyError(f"no provider for app table {table!r}; add one to app_export.PROVIDERS")
            cur = master.execute(PROVIDERS[table])
            available = [d[0] for d in cur.description]
            missing = set(columns) - set(available)
            if missing:
                raise KeyError(f"provider for {table!r} lacks columns {sorted(missing)}")
            order = [available.index(c) for c in columns]
            rows = [tuple(r[i] for i in order) for r in cur]
            placeholders = ", ".join("?" * len(columns))
            out.executemany(f"INSERT INTO `{table}` ({', '.join(columns)}) VALUES ({placeholders})", rows)
            counts[table] = len(rows)

        meta = {"data_version": str(data_version), "built_at": time.strftime("%Y-%m-%d %H:%M:%S"),
                **{f"count_{k}": str(v) for k, v in counts.items()}}
        if any(e["tableName"] == "meta" for e in schema["entities"]):
            out.executemany("INSERT INTO meta (`key`, value) VALUES (?, ?)", meta.items())

        out.execute(f"PRAGMA user_version = {int(schema['version'])}")
        out.commit()
        out.execute("VACUUM")
    finally:
        out.close()
    tmp.replace(out_db)

    info = {"data_version": data_version, "schema_version": schema["version"], "counts": counts}
    meta_file.write_text(json.dumps(info, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    return info

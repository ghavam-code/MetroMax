"""Read-only: which BRT ids in the shipped metro.db lack coordinates."""
import sqlite3

db = sqlite3.connect(r"D:\ALL_Code\26_Mobile_APP_Metro\android\app\src\main\assets\database\metro.db")
rows = db.execute(
    "select id, name_fa, lat, lon from station where id >= 5001 order by id"
).fetchall()
missing = [r for r in rows if r[2] is None or r[3] is None]
print("brt_stations", len(rows))
print("missing", len(missing))
for row in missing:
    print(row[0], row[1])
for sid in (5064, 5063, 5062, 5244, 101, 142):
    print("sample", db.execute("select id, name_fa, lat, lon from station where id=?", (sid,)).fetchone())

"""One-shot inspect of Poi and metro.db. Not part of the product."""
import json
import sqlite3
from pathlib import Path

REPO = Path(__file__).resolve().parents[2]
POI = REPO / "data/BRT_and_BUS_Tehran/old_database_2024"
METRO = REPO / "android/app/src/main/assets/database/metro.db"
GUIDE = REPO / "android/app/src/main/assets/guide/attractions.json"


def ro(path: Path) -> sqlite3.Connection:
    uri = "file:" + path.as_posix() + "?mode=ro&immutable=1"
    return sqlite3.connect(uri, uri=True)


c = ro(POI)
print("POI TABLES", [r[0] for r in c.execute("SELECT name FROM sqlite_master WHERE type='table' ORDER BY 1")])
print("POI SQL", c.execute("SELECT sql FROM sqlite_master WHERE name='Poi'").fetchone()[0])
print("COUNT", c.execute("SELECT COUNT(*) FROM Poi").fetchone()[0])
print("COLS", [r[1] for r in c.execute("PRAGMA table_info(Poi)")])
print("ID0", c.execute("SELECT id,name,category,type,latitude,longitude FROM Poi WHERE id=0").fetchall())
print("MINMAX ID", c.execute("SELECT MIN(id), MAX(id), COUNT(DISTINCT id) FROM Poi").fetchone())
print("UNIQUE NAMES", c.execute("SELECT COUNT(DISTINCT name) FROM Poi").fetchone()[0])
print("UNIQUE COORDS", c.execute("SELECT COUNT(*) FROM (SELECT DISTINCT latitude, longitude FROM Poi)").fetchone()[0])
print("NULL NAME", c.execute("SELECT COUNT(*) FROM Poi WHERE name IS NULL OR TRIM(name)=''").fetchone()[0])
print("NULL COORD", c.execute("SELECT COUNT(*) FROM Poi WHERE latitude IS NULL OR longitude IS NULL").fetchone()[0])
print("CATS")
for row in c.execute("SELECT category, COUNT(*) n FROM Poi GROUP BY category ORDER BY n DESC"):
    print(" ", row)
print("TYPES")
for row in c.execute("SELECT type, COUNT(*) n FROM Poi GROUP BY type ORDER BY n DESC"):
    print(" ", row)
print("SAMPLE SHARED")
for row in c.execute(
    """SELECT latitude, longitude, COUNT(*) n, GROUP_CONCAT(name, ' | ')
       FROM Poi GROUP BY latitude, longitude HAVING n>1 ORDER BY n DESC LIMIT 8"""
):
    print(" ", row)
c.close()

m = ro(METRO)
print("METRO TABLES", [r[0] for r in m.execute("SELECT name FROM sqlite_master WHERE type='table' ORDER BY 1")])
print("STATION COLS", [r[1] for r in m.execute("PRAGMA table_info(station)")])
print("LINE COLS", [r[1] for r in m.execute("PRAGMA table_info(line)")])
print("ROUTE COLS", [r[1] for r in m.execute("PRAGMA table_info(route)")])
print("STOP COLS", [r[1] for r in m.execute("PRAGMA table_info(route_stop)")])
print("STATION COUNT", m.execute("SELECT COUNT(*) FROM station").fetchone()[0])
print("LINE NETWORKS")
for row in m.execute("SELECT network, COUNT(*) FROM line GROUP BY network"):
    print(" ", row)
print("STATION ID RANGES")
print("  min/max", m.execute("SELECT MIN(id), MAX(id) FROM station").fetchone())
print("  >=100000", m.execute("SELECT COUNT(*) FROM station WHERE id>=100000").fetchone()[0])
print("  5000-99999", m.execute("SELECT COUNT(*) FROM station WHERE id BETWEEN 5000 AND 99999").fetchone()[0])
print("  <5000", m.execute("SELECT COUNT(*) FROM station WHERE id<5000").fetchone()[0])
print("LINES")
for row in m.execute("SELECT id, name_fa, network FROM line ORDER BY id"):
    print(" ", row)
m.close()

g = json.loads(GUIDE.read_text(encoding="utf-8"))
print("GUIDE PLACES", len(g["places"]), "FACILITIES", len(g.get("facilities", [])), "VERSION", g["version"])
print("GUIDE CATS", sorted({p["c"] for p in g["places"]}))
print("GUIDE STATION IDS SAMPLE", sorted({p["s"] for p in g["places"]})[:8], "...", sorted({p["s"] for p in g["places"]})[-8:])
print("GUIDE BRT IDS", [p["s"] for p in g["places"] if p["s"] >= 5000][:10], "count", sum(1 for p in g["places"] if p["s"] >= 5000))

import sqlite3
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
c = sqlite3.connect(str(ROOT / "data" / "metro_master.db"))
print("station", [x[1] for x in c.execute("PRAGMA table_info(station)")])
print("route_stop", [x[1] for x in c.execute("PRAGMA table_info(route_stop)")])
print("route", [x[1] for x in c.execute("PRAGMA table_info(route)")])
print(c.execute("SELECT sql FROM sqlite_master WHERE name='station'").fetchone()[0])
print(c.execute("SELECT sql FROM sqlite_master WHERE name='route_stop'").fetchone()[0])

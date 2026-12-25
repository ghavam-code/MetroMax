# -*- coding: utf-8 -*-
"""Read-only check of bundled metro.db line networks."""
import sqlite3

db = sqlite3.connect(r"D:\ALL_Code\26_Mobile_APP_Metro\android\app\src\main\assets\database\metro.db")
print("networks", list(db.execute("select network, count(*) from line group by network")))
print("brt", list(db.execute("select id, network, active from line where id like 'brt%'")))

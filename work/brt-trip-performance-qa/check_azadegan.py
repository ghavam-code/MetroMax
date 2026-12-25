# -*- coding: utf-8 -*-
import sqlite3
db = sqlite3.connect(r"D:\ALL_Code\26_Mobile_APP_Metro\android\app\src\main\assets\database\metro.db")
for row in db.execute("select id, name_fa from station where name_fa like '%آزادگان%' or id in (101,5244,5054,127)"):
    print(row)

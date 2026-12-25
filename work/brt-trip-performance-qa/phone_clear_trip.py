# -*- coding: utf-8 -*-
import os, sys, time
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import phone_qa as q

xml = q.dump()
clears = [n for n in q.nodes(xml) if n[0] == "✕"]
for item in clears:
    q.tap((item[1] + item[3]) // 2, (item[2] + item[4]) // 2, 0.5)
q.shot("58-trip-cleared.png")

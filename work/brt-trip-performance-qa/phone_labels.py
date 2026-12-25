# -*- coding: utf-8 -*-
import phone_qa as q

xml = q.dump()
for label, x1, y1, x2, y2 in q.nodes(xml):
    print(f"{label}\t{x1}\t{y1}\t{x2}\t{y2}")

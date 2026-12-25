# -*- coding: utf-8 -*-
"""Toggle BRT and nudge the map so a stale recording cannot hide the result."""
import phone_qa as q
import phone_layers as layers

xml = layers.open_panel()
rows = layers.switches(xml)
checked, x, y, _ = rows[1]
print("BRT_BEFORE", "on" if checked else "off")
q.tap(x, y, 0.6)
xml = q.dump()
rows = layers.switches(xml)
print("BRT_AFTER_TAP", "on" if rows[1][0] else "off")
q.shot("293-brt-toggled.png")

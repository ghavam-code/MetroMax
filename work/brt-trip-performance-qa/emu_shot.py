# -*- coding: utf-8 -*-
import time
import emu_qa as q

time.sleep(2)
print("SIZE", q.sh("wm", "size").strip())
q.shot("emu-live-wait.png")

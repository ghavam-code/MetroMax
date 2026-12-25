# -*- coding: utf-8 -*-
"""Wake the phone and return to passenger Debug. Serial stays local."""
import time

import phone_qa as q

q.adb("shell", "input", "keyevent", "224")
time.sleep(0.6)
q.adb("shell", "wm", "dismiss-keyguard")
time.sleep(0.4)
q.adb("shell", "am", "start", "-n", "ir.metromax.debug/ir.metromax.ui.MainActivity")
time.sleep(1.5)
print("TOP", q.top())

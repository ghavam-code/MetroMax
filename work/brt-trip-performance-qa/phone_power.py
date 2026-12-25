# -*- coding: utf-8 -*-
"""Read wake state only. Serial stays local."""
import phone_qa as q

power = q.sh("dumpsys", "power")
display = q.sh("dumpsys", "display")
for line in power.splitlines():
    if "mWakefulness=" in line or "Display Power: state=" in line or "mHoldingDisplay" in line:
        print(line.strip())
for line in display.splitlines():
    if "mScreenState=" in line or "mGlobalDisplayState" in line:
        print(line.strip())
print("TOP", q.top() or "NONE")

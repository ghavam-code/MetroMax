# -*- coding: utf-8 -*-
"""Background, admin launch, crash scan. Serial stays local."""
import subprocess
import time

import phone_qa as q

ADB = q.ADB
SERIAL = q.SERIAL


def adb(*args):
    return subprocess.run([ADB, "-s", SERIAL, *args], capture_output=True)


def sh(*args):
    return adb("shell", *args).stdout.decode("utf-8", "replace")


cmd = __import__("sys").argv[1]
if cmd == "location":
    print(sh("cmd", "location", "is-location-enabled").strip())
elif cmd == "background":
    q.require_app()
    adb("shell", "input", "keyevent", "3")
    time.sleep(2.0)
    print("AFTER_HOME", q.top())
    adb("shell", "am", "start", "-n", "ir.metromax.debug/ir.metromax.ui.MainActivity")
    time.sleep(1.5)
    q.shot("222-background-return.png")
    print("TOP", q.top())
elif cmd == "admin":
    adb("shell", "am", "start", "-n", "ir.metromax.admin.debug/ir.metromax.ui.MainActivity")
    time.sleep(2.5)
    print("TOP", q.top())
    adb("shell", "screencap", "-p", "/sdcard/qa.png")
    adb("pull", "/sdcard/qa.png", q.SHOT + "/223-admin.png")
elif cmd == "admin-wait":
    time.sleep(4.0)
    print("TOP", q.top())
    adb("shell", "screencap", "-p", "/sdcard/qa.png")
    adb("pull", "/sdcard/qa.png", q.SHOT + "/225-admin-main.png")
    xml = q.dump() if "ir.metromax" in q.top() else ""
    labels = [n[0] for n in q.nodes(xml)] if xml else []
    print("LABELS", labels[:40])
elif cmd == "user":
    adb("shell", "am", "start", "-n", "ir.metromax.debug/ir.metromax.ui.MainActivity")
    time.sleep(1.5)
    q.shot("224-user-return.png")
    print("TOP", q.top())
elif cmd == "crash":
    text = sh("logcat", "-d", "-t", "200", "AndroidRuntime:E", "*:S")
    hits = [line for line in text.splitlines() if "metromax" in line.lower() or "FATAL" in line]
    print("CRASH_LINES", len(hits))
    for line in hits[:20]:
        print(line)
elif cmd == "pinch":
    q.require_app()
    out = sh("input", "motionevent", "DOWN", "300", "900")
    print("MOTION", out.strip() or "sent")
else:
    raise SystemExit("unknown")

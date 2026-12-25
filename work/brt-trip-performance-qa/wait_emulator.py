# -*- coding: utf-8 -*-
import subprocess
import time

ADB = r"D:\DevTools\Android\sdk\platform-tools\adb.exe"
SERIAL = "emulator-5580"


def boot():
    out = subprocess.run(
        [ADB, "-s", SERIAL, "shell", "getprop", "sys.boot_completed"],
        capture_output=True,
    ).stdout.decode("utf-8", "replace").strip()
    return out == "1"


for _ in range(60):
    if boot():
        print("BOOTED")
        raise SystemExit(0)
    time.sleep(3)
print("TIMEOUT")
raise SystemExit(1)

# -*- coding: utf-8 -*-
"""Install Debug APKs with -r. Serial stays local; versions are printed without it."""
import re
import subprocess

import phone_qa as q

APKS = [
    (r"D:\ALL_Code\26_Mobile_APP_Metro\android\app\build\outputs\apk\user\debug\app-user-debug.apk",
     "ir.metromax.debug"),
    (r"D:\ALL_Code\26_Mobile_APP_Metro\android\app\build\outputs\apk\admin\debug\app-admin-debug.apk",
     "ir.metromax.admin.debug"),
]


def version(package):
    text = q.sh("dumpsys", "package", package)
    name = re.search(r"versionName=(\S+)", text)
    code = re.search(r"versionCode=(\d+)", text)
    debug = "DEBUGGABLE" in text or "DEBUG" in text
    return (name.group(1) if name else "?"), (code.group(1) if code else "?"), debug


for _, package in APKS:
    name, code, debug = version(package)
    print("BEFORE", package, name, code, "debug" if debug else "not-debug")

for apk, package in APKS:
    result = subprocess.run([q.ADB, "-s", q.SERIAL, "install", "-r", apk], capture_output=True)
    print("INSTALL", package, result.returncode, result.stdout.decode("utf-8", "replace").strip())
    if result.returncode != 0:
        print(result.stderr.decode("utf-8", "replace"))
        raise SystemExit(result.returncode)
    name, code, debug = version(package)
    print("AFTER", package, name, code, "debug" if debug else "not-debug")
    if name != "1.1.157" or code != "162":
        raise SystemExit("VERSION_MISMATCH " + package)

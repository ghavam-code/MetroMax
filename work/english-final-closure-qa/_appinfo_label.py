"""Open App Info and print the shown title. No screenshot."""
import os
import re
import subprocess
import sys
import time

ADB = r"D:\DevTools\Android\sdk\platform-tools\adb.exe"
SERIAL = "A9SSBB4B12109658"
ENV = dict(os.environ, MSYS_NO_PATHCONV="1")
PKG = sys.argv[1]
DEST = os.path.join(os.environ.get("TEMP", "."), "appinfo.xml")

subprocess.run(
    [ADB, "-s", SERIAL, "shell", "am", "start", "-a", "android.settings.APPLICATION_DETAILS_SETTINGS", "-d", f"package:{PKG}"],
    capture_output=True,
    env=ENV,
)
time.sleep(1.5)
subprocess.run([ADB, "-s", SERIAL, "shell", "uiautomator", "dump", "/sdcard/u.xml"], capture_output=True, env=ENV)
subprocess.run([ADB, "-s", SERIAL, "pull", "/sdcard/u.xml", DEST], capture_output=True, env=ENV)
xml = open(DEST, encoding="utf-8").read()
seen = []
for match in re.finditer(r'text="([^"]+)"', xml):
    text = match.group(1).strip()
    if text and text not in seen:
        seen.append(text)
print("pkg", PKG)
print("texts", " | ".join(seen[:20]))

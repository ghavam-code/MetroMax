"""Read launcher icon labels without a screenshot. Launcher is not MetroMax."""
import os
import re
import subprocess

ADB = r"D:\DevTools\Android\sdk\platform-tools\adb.exe"
SERIAL = "A9SSBB4B12109658"
ENV = dict(os.environ, MSYS_NO_PATHCONV="1")
DEST = os.path.join(os.environ.get("TEMP", "."), "launcher.xml")

subprocess.run([ADB, "-s", SERIAL, "shell", "uiautomator", "dump", "/sdcard/u.xml"], capture_output=True, env=ENV)
subprocess.run([ADB, "-s", SERIAL, "pull", "/sdcard/u.xml", DEST], capture_output=True, env=ENV)
xml = open(DEST, encoding="utf-8").read()
for match in re.finditer(r'(?:text|content-desc)="([^"]*)"', xml):
    text = match.group(1).strip()
    if text and ("مترو" in text or "Metro" in text or "metro" in text or "Max" in text):
        print(text)

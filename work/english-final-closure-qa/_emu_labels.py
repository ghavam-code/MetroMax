"""Read MetroMax titles on the emulator after a system-locale change. No phone."""
import os
import re
import subprocess
import sys
import time

ADB = r"D:\DevTools\Android\sdk\platform-tools\adb.exe"
SERIAL = "emulator-5580"
ENV = dict(os.environ, MSYS_NO_PATHCONV="1")
DEST = os.path.join(os.environ.get("TEMP", "."), "emu-ui.xml")


def adb(*args):
    return subprocess.run([ADB, "-s", SERIAL, *args], capture_output=True, env=ENV)


def dump_texts():
    adb("shell", "uiautomator", "dump", "/sdcard/u.xml")
    adb("pull", "/sdcard/u.xml", DEST)
    xml = open(DEST, encoding="utf-8").read()
    texts = []
    for match in re.finditer(r'text="([^"]+)"', xml):
        text = match.group(1).strip()
        if text and text not in texts:
            texts.append(text)
    return texts[:15]


locale = sys.argv[1]
pkg = sys.argv[2]
adb("shell", "settings", "put", "system", "system_locales", locale)
adb("shell", "am", "force-stop", pkg)
adb("shell", "am", "start", "-n", f"{pkg}/ir.metromax.LauncherPro")
time.sleep(3)
print(locale, pkg, " | ".join(dump_texts()))

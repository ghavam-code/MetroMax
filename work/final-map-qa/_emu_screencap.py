"""Save an emulator screenshot only when MetroMax is the top activity."""
import os
import subprocess
import sys

ADB = r"D:\DevTools\Android\sdk\platform-tools\adb.exe"
SERIAL = "emulator-5580"
ENV = dict(os.environ, MSYS_NO_PATHCONV="1")


def adb(*args):
    return subprocess.run([ADB, "-s", SERIAL, *args], capture_output=True, env=ENV)


def top():
    out = adb("shell", "dumpsys", "activity", "activities").stdout.decode("utf-8", "replace")
    for line in out.splitlines():
        if "topResumedActivity" in line:
            return line
    return ""


if __name__ == "__main__":
    dest = sys.argv[1]
    activity = top()
    if "ir.metromax" not in activity:
        print("REFUSED not MetroMax:", activity)
        sys.exit(2)
    png = adb("exec-out", "screencap", "-p").stdout
    os.makedirs(os.path.dirname(dest) or ".", exist_ok=True)
    with open(dest, "wb") as handle:
        handle.write(png)
    print("saved", dest, "bytes", len(png))
    print(activity.strip())

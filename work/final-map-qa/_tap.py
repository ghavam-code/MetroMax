"""Tap or swipe on the test phone. Temporary helper, not for Git."""
import os
import subprocess
import sys

ADB = r"D:\DevTools\Android\sdk\platform-tools\adb.exe"
SERIAL = "A9SSBB4B12109658"
ENV = dict(os.environ, MSYS_NO_PATHCONV="1")


def adb(*args):
    subprocess.run([ADB, "-s", SERIAL, *args], capture_output=True, env=ENV, check=False)


if __name__ == "__main__":
    cmd = sys.argv[1]
    if cmd == "tap":
        adb("shell", "input", "tap", sys.argv[2], sys.argv[3])
    elif cmd == "swipe":
        adb("shell", "input", "swipe", *sys.argv[2:7])
    elif cmd == "key":
        adb("shell", "input", "keyevent", sys.argv[2])
    else:
        raise SystemExit("tap|swipe|key")

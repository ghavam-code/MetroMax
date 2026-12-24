"""Leave the live map and return, ten times. Temporary helper, not for Git."""
import os
import subprocess
import time

ADB = r"D:\DevTools\Android\sdk\platform-tools\adb.exe"
SERIAL = "emulator-5580"
ENV = dict(os.environ, MSYS_NO_PATHCONV="1")


def adb(*args):
    subprocess.run([ADB, "-s", SERIAL, *args], capture_output=True, env=ENV, check=False)


if __name__ == "__main__":
    for i in range(10):
        adb("shell", "input", "tap", "1003", "224")
        time.sleep(0.7)
        adb("shell", "input", "tap", "354", "753")
        time.sleep(0.8)
        adb("shell", "input", "tap", "1003", "224")
        time.sleep(0.7)
        adb("shell", "input", "tap", "816", "753")
        time.sleep(0.9)
        print("cycle", i + 1)

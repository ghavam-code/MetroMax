"""Scroll the trip page from the left edge so the way map is not panned. Temporary helper."""
import os
import subprocess
import sys
import time

ADB = r"D:\DevTools\Android\sdk\platform-tools\adb.exe"
SERIAL = "emulator-5580"
ENV = dict(os.environ, MSYS_NO_PATHCONV="1")


def swipe(y1, y2):
    subprocess.run(
        [ADB, "-s", SERIAL, "shell", "input", "swipe", "40", str(y1), "40", str(y2), "280"],
        capture_output=True,
        env=ENV,
        check=False,
    )


if __name__ == "__main__":
    cycles = int(sys.argv[1]) if len(sys.argv) > 1 else 10
    for i in range(cycles):
        swipe(1900, 400)
        time.sleep(0.35)
        swipe(500, 1900)
        time.sleep(0.45)
        print("cycle", i + 1)

# -*- coding: utf-8 -*-
"""Cold and warm start timings. Does not clear app data."""
import os
import subprocess
import time

ADB = r"D:\DevTools\Android\sdk\platform-tools\adb.exe"
SERIAL = "A9SSBB4B12109658"
PKG = "ir.metromax.debug"
ACT = "ir.metromax.debug/ir.metromax.ui.MainActivity"
ROOT = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(ROOT, "benchmarks", "raw", "phone-start.txt")


def adb(*args):
    return subprocess.run([ADB, "-s", SERIAL, *args], capture_output=True)


def start():
    text = adb("shell", "am", "start", "-W", "-n", ACT).stdout.decode("utf-8", "replace")
    total = None
    for line in text.splitlines():
        if line.startswith("TotalTime:"):
            total = int(line.split(":")[1].strip())
    return total, text


def main():
    lines = []
    for i in range(1, 4):
        adb("shell", "am", "force-stop", PKG)
        time.sleep(1.0)
        total, _ = start()
        lines.append(f"cold{i} {total}")
        print(lines[-1], flush=True)
        time.sleep(1.5)
    for i in range(1, 4):
        adb("shell", "input", "keyevent", "3")
        time.sleep(1.0)
        total, _ = start()
        lines.append(f"warm{i} {total}")
        print(lines[-1], flush=True)
        time.sleep(1.0)
    open(OUT, "w", encoding="utf-8").write("\n".join(lines) + "\n")
    print("WROTE", OUT)


if __name__ == "__main__":
    main()

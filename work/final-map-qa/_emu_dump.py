"""Dump visible UI texts of the emulator. Temporary helper, not for Git."""
import os
import re
import subprocess
import sys
import tempfile

ADB = r"D:\DevTools\Android\sdk\platform-tools\adb.exe"
SERIAL = "emulator-5580"
ENV = dict(os.environ, MSYS_NO_PATHCONV="1")


def adb(*args):
    return subprocess.run([ADB, "-s", SERIAL, *args], capture_output=True, env=ENV)


def dump():
    adb("shell", "uiautomator", "dump", "/sdcard/u.xml")
    path = os.path.join(tempfile.gettempdir(), "emu-u.xml")
    adb("pull", "/sdcard/u.xml", path)
    return open(path, encoding="utf-8").read()


def texts(xml):
    found = []
    for match in re.finditer(
        r'(?:text|content-desc)="([^"]*)"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',
        xml,
    ):
        text = match.group(1).strip()
        if text:
            found.append((text, match.group(2), match.group(3), match.group(4), match.group(5)))
    return found


if __name__ == "__main__":
    xml = dump()
    for text, x1, y1, x2, y2 in texts(xml):
        print(f"{text}\t{x1},{y1}-{x2},{y2}")
    if len(sys.argv) > 1:
        needle = sys.argv[1]
        for text, x1, y1, x2, y2 in texts(xml):
            if needle in text:
                cx = (int(x1) + int(x2)) // 2
                cy = (int(y1) + int(y2)) // 2
                print(f"HIT {cx} {cy}")
                break
        else:
            for match in re.finditer(
                r'content-desc="([^"]*)"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',
                xml,
            ):
                if needle in match.group(1):
                    cx = (int(match.group(2)) + int(match.group(4))) // 2
                    cy = (int(match.group(3)) + int(match.group(5))) // 2
                    print(f"HIT {cx} {cy}")
                    break

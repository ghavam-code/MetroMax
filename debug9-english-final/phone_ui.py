"""Dump MetroMax UI on the named phone. Does not screenshot."""
from __future__ import annotations

import re
import subprocess
import sys
from pathlib import Path

ADB = r"D:\DevTools\Android\sdk\platform-tools\adb.exe"
SERIAL = "A9SSBB4B12109658"
OUT = Path(__file__).resolve().parent / "phone"


def adb(*args: str) -> str:
    result = subprocess.run([ADB, "-s", SERIAL, *args], capture_output=True)
    return result.stdout.decode("utf-8", "replace")


def top() -> str:
    text = adb("shell", "dumpsys", "activity", "activities")
    for line in text.splitlines():
        if "topResumedActivity" in line or "mResumedActivity" in line:
            return line.strip()
    return ""


def dump(name: str) -> str:
    OUT.mkdir(parents=True, exist_ok=True)
    remote = "/sdcard/metromax-ui.xml"
    adb("shell", "uiautomator", "dump", remote)
    local = OUT / name
    subprocess.run([ADB, "-s", SERIAL, "pull", remote, str(local)], capture_output=True)
    return local.read_text(encoding="utf-8")


def texts(xml: str) -> list[str]:
    return re.findall(r'text="([^"]+)"', xml)


def bounds(xml: str, needle: str):
    for match in re.finditer(
        r'text="([^"]*)"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml
    ):
        if needle in match.group(1):
            x = (int(match.group(2)) + int(match.group(4))) // 2
            y = (int(match.group(3)) + int(match.group(5))) // 2
            return x, y, match.group(1)
    for match in re.finditer(
        r'content-desc="([^"]*)"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml
    ):
        if needle in match.group(1):
            x = (int(match.group(2)) + int(match.group(4))) // 2
            y = (int(match.group(3)) + int(match.group(5))) // 2
            return x, y, match.group(1)
    return None


def tap(x: int, y: int) -> None:
    adb("shell", "input", "tap", str(x), str(y))


if __name__ == "__main__":
    cmd = sys.argv[1]
    if cmd == "top":
        print(top())
    elif cmd == "dump":
        xml = dump(sys.argv[2])
        print("TOP", top())
        print("\n".join(texts(xml)[:80]))
    elif cmd == "tap":
        xml = dump("before-tap.xml")
        found = bounds(xml, sys.argv[2])
        if not found:
            print("not found", sys.argv[2])
            print("\n".join(texts(xml)[:80]))
            raise SystemExit(1)
        print("tap", found)
        tap(found[0], found[1])
    else:
        raise SystemExit("usage: top | dump name | tap text")

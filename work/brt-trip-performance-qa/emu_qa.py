# -*- coding: utf-8 -*-
"""Disposable emulator UI helpers. Serial stays local."""
import os
import re
import subprocess
import sys
import time

ADB = r"D:\DevTools\Android\sdk\platform-tools\adb.exe"
SERIAL = "emulator-5580"
ROOT = os.path.dirname(os.path.abspath(__file__))
SHOT = os.path.join(ROOT, "screenshots", "emulator")
ENV = dict(os.environ, PYTHONIOENCODING="utf-8")
os.makedirs(SHOT, exist_ok=True)


def adb(*args):
    return subprocess.run([ADB, "-s", SERIAL, *args], capture_output=True, env=ENV)


def sh(*args):
    return adb("shell", *args).stdout.decode("utf-8", "replace")


def top():
    for line in sh("dumpsys", "activity", "activities").splitlines():
        if "topResumedActivity" in line:
            return line.strip()
    return ""


def require_app():
    activity = top()
    if "ir.metromax" not in activity:
        raise SystemExit("REFUSED not MetroMax: " + activity)
    return activity


def dump():
    require_app()
    adb("shell", "uiautomator", "dump", "/sdcard/u.xml")
    path = os.path.join(ROOT, "emu-uidump.xml")
    adb("pull", "/sdcard/u.xml", path)
    return open(path, encoding="utf-8").read()


def nodes(xml):
    found = []
    for match in re.finditer(r"<node [^>]*>", xml):
        tag = match.group(0)
        text = re.search(r'text="([^"]*)"', tag)
        desc = re.search(r'content-desc="([^"]*)"', tag)
        bounds = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', tag)
        label = ((text.group(1) if text else "") or (desc.group(1) if desc else "")).strip()
        if label and bounds:
            found.append((label, int(bounds.group(1)), int(bounds.group(2)), int(bounds.group(3)), int(bounds.group(4))))
    return found


def find(needle, xml=None, exact=False):
    xml = xml or dump()
    for text, x1, y1, x2, y2 in nodes(xml):
        if needle.lower() == text.lower():
            return (x1 + x2) // 2, (y1 + y2) // 2, text
    if exact:
        return None
    for text, x1, y1, x2, y2 in nodes(xml):
        if needle.lower() in text.lower():
            return (x1 + x2) // 2, (y1 + y2) // 2, text
    return None


def tap(x, y, wait=0.5):
    require_app()
    adb("shell", "input", "tap", str(int(x)), str(int(y)))
    time.sleep(wait)


def tap_text(needle, wait=0.7, exact=False):
    hit = find(needle, exact=exact)
    if not hit:
        raise SystemExit("MISS " + needle)
    tap(hit[0], hit[1], wait)
    print("TAP", hit[2])
    return hit


def shot(name):
    require_app()
    raw = os.path.join(SHOT, name)
    adb("shell", "screencap", "-p", "/sdcard/emu.png")
    adb("pull", "/sdcard/emu.png", raw)
    xml = dump()
    open(os.path.join(SHOT, name.replace(".png", ".xml")), "w", encoding="utf-8").write(xml)
    print("SHOT", name, "labels", [n[0] for n in nodes(xml)][:20])
    return xml


if __name__ == "__main__":
    cmd = sys.argv[1]
    if cmd == "start":
        adb("shell", "am", "start", "-n", "ir.metromax.debug/ir.metromax.ui.MainActivity")
        time.sleep(2)
        shot(sys.argv[2] if len(sys.argv) > 2 else "emu-start.png")
    elif cmd == "dump":
        shot(sys.argv[2])
        print("TOP", top())
    elif cmd == "tap":
        tap_text(sys.argv[2])
        shot(sys.argv[3] if len(sys.argv) > 3 else "emu-tap.png")
    else:
        raise SystemExit("unknown")

# -*- coding: utf-8 -*-
"""Phone UI checks that do not start a trip. Serial stays local."""
import os
import re
import subprocess
import sys
import time

ADB = r"D:\DevTools\Android\sdk\platform-tools\adb.exe"
SERIAL = "A9SSBB4B12109658"
ROOT = r"D:\ALL_Code\26_Mobile_APP_Metro\work\brt-trip-performance-qa"
SHOT = os.path.join(ROOT, "screenshots", "physical-device")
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
    path = os.path.join(ROOT, "private-uidump.xml")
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


def find(needle, xml=None):
    xml = xml or dump()
    for text, x1, y1, x2, y2 in nodes(xml):
        if needle.lower() == text.lower():
            return (x1 + x2) // 2, (y1 + y2) // 2, text
    for text, x1, y1, x2, y2 in nodes(xml):
        if needle.lower() in text.lower():
            return (x1 + x2) // 2, (y1 + y2) // 2, text
    return None


def tap(x, y, wait=0.6):
    require_app()
    adb("shell", "input", "tap", str(int(x)), str(int(y)))
    time.sleep(wait)


def tap_text(needle, wait=0.8):
    hit = find(needle)
    if not hit:
        raise SystemExit("MISS " + needle)
    tap(hit[0], hit[1], wait)
    print("TAP", hit[2])
    return hit


def shot(name):
    require_app()
    png = adb("exec-out", "screencap", "-p").stdout
    dest = os.path.join(SHOT, name)
    with open(dest, "wb") as handle:
        handle.write(png)
    xml = dump()
    open(os.path.join(SHOT, name.replace(".png", ".xml")), "w", encoding="utf-8").write(xml)
    labels = [n[0] for n in nodes(xml)]
    print("SHOT", name, "labels", labels[:25])
    return xml


def key(code):
    adb("shell", "input", "keyevent", str(code))
    time.sleep(0.4)


def dismiss_location():
    xml = dump() if "ir.metromax" in top() else ""
    for label in ("No thanks", "نه ممنون", "Later", "بعداً"):
        hit = find(label, xml) if xml else None
        if hit:
            tap(hit[0], hit[1], 0.8)
            print("DISMISS", label)
            return


if __name__ == "__main__":
    cmd = sys.argv[1]
    if cmd == "dump":
        xml = shot(sys.argv[2])
        print("TOP", top())
    elif cmd == "tap":
        tap_text(sys.argv[2])
        dismiss_location()
        shot(sys.argv[3] if len(sys.argv) > 3 else "tap.png")
    elif cmd == "search":
        tap(360, 250, 0.7)
        adb("shell", "input", "text", sys.argv[2])
        time.sleep(1.0)
        shot(sys.argv[3])
    elif cmd == "back":
        key(4)
        shot(sys.argv[2] if len(sys.argv) > 2 else "back.png")
    else:
        raise SystemExit("unknown")

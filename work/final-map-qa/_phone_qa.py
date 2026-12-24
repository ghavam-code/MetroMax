"""Phone QA helper for MetroMax Debug. Temporary, not for Git. Never screenshots unless MetroMax is top."""
import os
import re
import subprocess
import sys
import tempfile
import time

ADB = r"D:\DevTools\Android\sdk\platform-tools\adb.exe"
SERIAL = "A9SSBB4B12109658"
ENV = dict(os.environ, MSYS_NO_PATHCONV="1")
SHOT_DIR = r"D:\ALL_Code\26_Mobile_APP_Metro\work\final-map-qa\screenshots\physical-device"


def adb(*args):
    return subprocess.run([ADB, "-s", SERIAL, *args], capture_output=True, env=ENV)


def top():
    out = adb("shell", "dumpsys", "activity", "activities").stdout.decode("utf-8", "replace")
    for line in out.splitlines():
        if "topResumedActivity" in line:
            return line
    return ""


def require_app():
    activity = top()
    if "ir.metromax" not in activity:
        raise SystemExit("REFUSED not MetroMax: " + activity)
    return activity


def dump():
    require_app()
    adb("shell", "uiautomator", "dump", "/sdcard/u.xml")
    path = os.path.join(tempfile.gettempdir(), "u.xml")
    adb("pull", "/sdcard/u.xml", path)
    return open(path, encoding="utf-8").read()


def nodes(xml):
    found = []
    for match in re.finditer(
        r'(?:text|content-desc)="([^"]*)"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',
        xml,
    ):
        text = match.group(1).strip()
        if text:
            found.append((text, int(match.group(2)), int(match.group(3)), int(match.group(4)), int(match.group(5))))
    for match in re.finditer(
        r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"[^>]*(?:text|content-desc)="([^"]*)"',
        xml,
    ):
        text = match.group(5).strip()
        if text:
            found.append((text, int(match.group(1)), int(match.group(2)), int(match.group(3)), int(match.group(4))))
    uniq = []
    seen = set()
    for item in found:
        if item not in seen:
            seen.add(item)
            uniq.append(item)
    return uniq


def print_nodes(xml=None):
    xml = xml or dump()
    for text, x1, y1, x2, y2 in nodes(xml):
        print(f"{text}\t{x1},{y1}-{x2},{y2}")


def find(needle, xml=None, exact=False):
    xml = xml or dump()
    for text, x1, y1, x2, y2 in nodes(xml):
        hit = text == needle if exact else needle.lower() in text.lower()
        if hit:
            return (x1 + x2) // 2, (y1 + y2) // 2, text, x1, y1, x2, y2
    return None


def tap(x, y, wait=0.5):
    require_app()
    adb("shell", "input", "tap", str(int(x)), str(int(y)))
    time.sleep(wait)


def tap_text(needle, exact=False, wait=0.7):
    hit = find(needle, exact=exact)
    if not hit:
        raise SystemExit("MISS " + needle)
    tap(hit[0], hit[1], wait)
    print("TAP", hit[2], hit[0], hit[1])
    return hit


def swipe(x1, y1, x2, y2, ms=350):
    require_app()
    adb("shell", "input", "swipe", str(x1), str(y1), str(x2), str(y2), str(ms))
    time.sleep(0.35)


def shot(name):
    activity = require_app()
    png = adb("exec-out", "screencap", "-p").stdout
    dest = os.path.join(SHOT_DIR, name)
    os.makedirs(SHOT_DIR, exist_ok=True)
    with open(dest, "wb") as handle:
        handle.write(png)
    print("SHOT", dest, "bytes", len(png))
    print(activity.strip())
    return dest


def key(code):
    adb("shell", "input", "keyevent", str(code))
    time.sleep(0.4)


if __name__ == "__main__":
    cmd = sys.argv[1]
    if cmd == "dump":
        print_nodes()
    elif cmd == "shot":
        shot(sys.argv[2])
    elif cmd == "tap":
        tap(sys.argv[2], sys.argv[3], float(sys.argv[4]) if len(sys.argv) > 4 else 0.5)
    elif cmd == "taptext":
        tap_text(sys.argv[2], exact="--exact" in sys.argv)
    elif cmd == "swipe":
        swipe(*map(int, sys.argv[2:7]))
    elif cmd == "find":
        hit = find(sys.argv[2], exact="--exact" in sys.argv)
        print("HIT", hit)
    else:
        raise SystemExit("dump|shot|tap|taptext|swipe|find")

"""Phone QA helper. Screenshots only when MetroMax is the top activity. No serial in reports."""
import os
import re
import subprocess
import sys
import tempfile
import time

ADB = r"D:\DevTools\Android\sdk\platform-tools\adb.exe"
SERIAL = "A9SSBB4B12109658"
ENV = dict(os.environ, MSYS_NO_PATHCONV="1")
ROOT = r"D:\ALL_Code\26_Mobile_APP_Metro\work\english-final-closure-qa"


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


def find(needle, xml=None, exact=False):
    xml = xml or dump()
    for text, x1, y1, x2, y2 in nodes(xml):
        hit = text == needle if exact else needle.lower() in text.lower()
        if hit:
            return (x1 + x2) // 2, (y1 + y2) // 2, text
    return None


def tap(x, y, wait=0.5):
    require_app()
    adb("shell", "input", "tap", str(int(x)), str(int(y)))
    time.sleep(wait)


def tap_text(needle, exact=False, wait=0.8):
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


def shot(folder, name):
    activity = require_app()
    png = adb("exec-out", "screencap", "-p").stdout
    dest = os.path.join(ROOT, "screenshots", folder, name)
    os.makedirs(os.path.dirname(dest), exist_ok=True)
    with open(dest, "wb") as handle:
        handle.write(png)
    print("SHOT", dest, "bytes", len(png))
    print(activity.strip())
    return dest


def key(code):
    adb("shell", "input", "keyevent", str(code))
    time.sleep(0.4)


def launch(pkg, activity):
    adb("shell", "am", "start", "-n", f"{pkg}/{activity}")
    time.sleep(2.2)


if __name__ == "__main__":
    cmd = sys.argv[1]
    if cmd == "dump":
        for text, x1, y1, x2, y2 in nodes(dump()):
            print(f"{text}\t{x1},{y1}-{x2},{y2}")
    elif cmd == "shot":
        shot(sys.argv[2], sys.argv[3])
    elif cmd == "taptext":
        tap_text(sys.argv[2], exact="--exact" in sys.argv)
    elif cmd == "swipe":
        swipe(*map(int, sys.argv[2:7]))
    elif cmd == "tap":
        tap(*map(float, sys.argv[2:4]))
        print("TAP", sys.argv[2], sys.argv[3])
    elif cmd == "launch":
        launch(sys.argv[2], sys.argv[3])
        print(top())
    elif cmd == "top":
        print(top())
    else:
        raise SystemExit("dump|shot|taptext|swipe|launch|top")

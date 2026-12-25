"""Phone QA helper for the performance mission. Serial stays in this local helper, not in reports."""
import os
import re
import subprocess
import tempfile
import time

ADB = r"D:\DevTools\Android\sdk\platform-tools\adb.exe"
SERIAL = "A9SSBB4B12109658"
ENV = dict(os.environ, MSYS_NO_PATHCONV="1", PYTHONIOENCODING="utf-8")
ROOT = r"D:\ALL_Code\26_Mobile_APP_Metro\work\performance-optimization-qa"


def adb(*args):
    return subprocess.run([ADB, "-s", SERIAL, *args], capture_output=True, env=ENV)


def sh(*args):
    return adb("shell", *args).stdout.decode("utf-8", "replace")


def top():
    out = sh("dumpsys", "activity", "activities")
    for line in out.splitlines():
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
    path = os.path.join(tempfile.gettempdir(), "u.xml")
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
            found.append((
                label,
                int(bounds.group(1)),
                int(bounds.group(2)),
                int(bounds.group(3)),
                int(bounds.group(4)),
            ))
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
    time.sleep(0.2)


def shot(folder, name):
    activity = require_app()
    png = adb("exec-out", "screencap", "-p").stdout
    dest = os.path.join(ROOT, "screenshots", folder, name)
    os.makedirs(os.path.dirname(dest), exist_ok=True)
    with open(dest, "wb") as handle:
        handle.write(png)
    print("SHOT", dest, "bytes", len(png))
    print(activity)
    return dest


def key(code):
    adb("shell", "input", "keyevent", str(code))
    time.sleep(0.4)


def launch(pkg, activity="ir.metromax.LauncherPro"):
    adb("shell", "am", "start", "-n", f"{pkg}/{activity}")
    time.sleep(2.4)

"""Tiny adb UI driver: ui.py tap "<text>" [scrolls]   -> taps the element whose text contains <text> (scrolls down to find it)."""
import re, subprocess, sys, os, time

ADB = r"D:\DevTools\Android\sdk\platform-tools\adb.exe"
SP = __import__("tempfile").gettempdir()
env = dict(os.environ, MSYS_NO_PATHCONV="1")


def adb(*a):
    return subprocess.run([ADB, *a], capture_output=True, env=env).stdout.decode("utf-8", "replace")


def dump():
    adb("shell", "uiautomator", "dump", "/sdcard/u.xml")
    adb("pull", "/sdcard/u.xml", SP + r"\u.xml")
    return open(SP + r"\u.xml", encoding="utf-8").read()


def find(text, s):
    for m in re.finditer(r'text="([^"]*)"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', s):
        if text in m.group(1):
            return (int(m.group(2)) + int(m.group(4))) // 2, (int(m.group(3)) + int(m.group(5))) // 2
    return None


if __name__ == "__main__":
    cmd, text = sys.argv[1], sys.argv[2]
    scrolls = int(sys.argv[3]) if len(sys.argv) > 3 else 6
    for i in range(scrolls + 1):
        xy = find(text, dump())
        if xy:
            if cmd == "tap":
                adb("shell", "input", "tap", str(xy[0]), str(xy[1]))
            print("found", xy)
            sys.exit(0)
        adb("shell", "input", "swipe", "400", "1300", "400", "500", "300")
        time.sleep(0.6)
    print("not found")
    sys.exit(1)

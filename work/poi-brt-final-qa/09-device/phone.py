"""Serial-specific Honor helpers for this QA pass. Does not change system settings."""
import re
import subprocess
import sys
import time
from pathlib import Path

ADB = r"D:\DevTools\Android\sdk\platform-tools\adb.exe"
SERIAL = "A9SSBB4B12109658"
PKG = "ir.metromax.debug"
ACT = "ir.metromax.debug/ir.metromax.ui.MainActivity"
HERE = Path(__file__).resolve().parent
SHOTS = HERE.parent / "screenshots"


def adb(*args: str) -> str:
    return subprocess.run(
        [ADB, "-s", SERIAL, *args],
        capture_output=True,
        text=True,
        encoding="utf-8",
        errors="replace",
    ).stdout


def dump(name: str) -> str:
    adb("shell", "uiautomator", "dump", "/sdcard/u.xml")
    dest = HERE / name
    subprocess.check_call([ADB, "-s", SERIAL, "pull", "/sdcard/u.xml", str(dest)])
    return dest.read_text(encoding="utf-8")


def texts(xml: str) -> list[str]:
    return re.findall(r'text="([^"]+)"', xml)


def tap(xml: str, query: str) -> bool:
    nodes = list(re.finditer(r"<node [^>]*>", xml))

    def hit(require_exact: bool) -> bool:
        for m in nodes:
            node = m.group(0)
            label = re.search(r'text="([^"]*)"', node)
            desc = re.search(r'content-desc="([^"]*)"', node)
            bounds = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', node)
            text = label.group(1) if label else ""
            description = desc.group(1) if desc else ""
            hay = text + " " + description
            matched = text == query or description == query
            if not require_exact:
                matched = matched or query in hay
            if matched and bounds:
                x = (int(bounds.group(1)) + int(bounds.group(3))) // 2
                y = (int(bounds.group(2)) + int(bounds.group(4))) // 2
                adb("shell", "input", "tap", str(x), str(y))
                print("tapped", query, x, y)
                return True
        return False

    if hit(True) or hit(False):
        return True
    print("not found", query)
    return False


def shot(name: str) -> None:
    top = adb("shell", "dumpsys", "activity", "activities")
    if PKG not in top and "metromax" not in top:
        print("skip screenshot; MetroMax is not visible")
        return
    SHOTS.mkdir(parents=True, exist_ok=True)
    raw = subprocess.run(
        [ADB, "-s", SERIAL, "exec-out", "screencap", "-p"],
        capture_output=True,
    ).stdout
    (SHOTS / name).write_bytes(raw)
    print("shot", name, len(raw))


def mem(label: str) -> str:
    raw = adb("shell", "dumpsys", "meminfo", PKG)
    def grab(key):
        m = re.search(rf"{re.escape(key)}\s+(\d+)", raw)
        return m.group(1) if m else "?"
    line = (
        f"{label}: TOTAL {grab('TOTAL PSS:')}  Java {grab('Java Heap:')}  "
        f"Native {grab('Native Heap:')}  Graphics {grab('Graphics:')}"
    )
    print(line)
    return line


def launch() -> None:
    adb("shell", "am", "start", "-n", ACT)
    time.sleep(2.5)


if __name__ == "__main__":
    cmd = sys.argv[1]
    if cmd == "launch":
        launch()
    elif cmd == "dump":
        xml = dump(sys.argv[2])
        print("\n".join(texts(xml)[:80]))
    elif cmd == "tap":
        xml = dump("ui-last.xml")
        tap(xml, sys.argv[2])
    elif cmd == "shot":
        shot(sys.argv[2])
    elif cmd == "mem":
        mem(sys.argv[2] if len(sys.argv) > 2 else "mem")
    elif cmd == "back":
        adb("shell", "input", "keyevent", "4")

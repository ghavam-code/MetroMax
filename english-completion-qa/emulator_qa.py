"""First-run the emulator app in English and capture names, search, guide and calendar."""
from __future__ import annotations

import subprocess
import time
import xml.etree.ElementTree as ET
from pathlib import Path

ADB = r"D:\DevTools\Android\sdk\platform-tools\adb.exe"
SERIAL = "emulator-5580"
PKG = "ir.metromax.debug"
OUT = Path(__file__).resolve().parent / "emulator" / "manual"
DUMP = OUT / "_tmp.xml"


def adb(*args: str, check: bool = False) -> subprocess.CompletedProcess:
    return subprocess.run(
        [ADB, "-s", SERIAL, *args],
        capture_output=True,
        check=check,
    )


def grant() -> None:
    for perm in (
        "android.permission.ACCESS_FINE_LOCATION",
        "android.permission.ACCESS_COARSE_LOCATION",
        "android.permission.READ_PHONE_STATE",
        "android.permission.POST_NOTIFICATIONS",
    ):
        adb("shell", "pm", "grant", PKG, perm)
    adb("shell", "appops", "set", PKG, "SYSTEM_ALERT_WINDOW", "allow")
    adb("shell", "dumpsys", "deviceidle", "whitelist", f"+{PKG}")
    adb("shell", "cmd", "location", "set-location-enabled", "true")


def focus_ok() -> bool:
    out = adb("shell", "dumpsys", "window").stdout.decode("utf-8", "replace")
    for line in out.splitlines():
        if "mCurrentFocus" in line:
            return PKG in line
    return False


def dump() -> ET.Element:
    adb("shell", "uiautomator", "dump", "/sdcard/u.xml")
    adb("pull", "/sdcard/u.xml", str(DUMP))
    return ET.parse(DUMP).getroot()


def texts() -> list[str]:
    found = []
    for node in dump().iter("node"):
        value = (node.get("text") or "").strip()
        desc = (node.get("content-desc") or "").strip()
        if value:
            found.append(value)
        elif desc:
            found.append(desc)
    return found


def tap_any(*labels: str) -> bool:
    tree = dump()
    for node in tree.iter("node"):
        value = node.get("text") or ""
        desc = node.get("content-desc") or ""
        if value in labels or desc in labels:
            bounds = node.get("bounds") or ""
            if not bounds.startswith("["):
                continue
            parts = bounds.replace("][", ",").replace("[", "").replace("]", "").split(",")
            x1, y1, x2, y2 = map(int, parts)
            adb("shell", "input", "tap", str((x1 + x2) // 2), str((y1 + y2) // 2))
            print("tap", value or desc)
            return True
    print("missing", labels, "have", texts()[:12])
    return False


def shot(name: str) -> None:
    if not focus_ok():
        raise RuntimeError(f"MetroMax is not top before {name}")
    adb("shell", "screencap", "-p", "/sdcard/mm-now.png")
    adb("pull", "/sdcard/mm-now.png", str(OUT / name))
    print("shot", name)


def wait_text(*labels: str, seconds: float = 12) -> bool:
    deadline = time.time() + seconds
    while time.time() < deadline:
        have = texts()
        if any(label in have for label in labels):
            return True
        time.sleep(0.4)
    return False


def first_run() -> None:
    adb("shell", "am", "force-stop", PKG)
    adb("shell", "am", "start", "-n", f"{PKG}/ir.metromax.ui.MainActivity")
    time.sleep(2.5)
    wait_text("English", "فارسی", seconds=20)
    shot("01-language.png")
    tap_any("English")
    time.sleep(0.4)
    tap_any("ادامه / Continue", "Continue")
    time.sleep(1.5)
    for _ in range(24):
        have = texts()
        print("screen", have[:10])
        if "Menu" in have or "Live map" in have or "Live" in have:
            shot("08-home.png")
            return
        tapped = False
        for label in (
            "Start",
            "Tehran and Karaj",
            "Continue",
            "Skip the tour",
            "Go to accesses",
            "Later",
            "I allow",
            "Enter MetroMax",
            "شروع",
            "تهران و کرج",
            "ادامه",
            "رد شدن از معرفی",
            "بریم سراغ دسترسی‌ها",
            "بعداً",
            "اجازه می‌دهم",
            "ورود به مترومکس",
        ):
            if label in have and tap_any(label):
                tapped = True
                time.sleep(1.0)
                break
        if not tapped:
            time.sleep(0.8)
    shot("08-stuck.png")
    raise SystemExit("first run did not reach home")


def type_search(query: str) -> None:
    tree = dump()
    for node in tree.iter("node"):
        hint = (node.get("text") or "") + (node.get("content-desc") or "")
        cls = node.get("class") or ""
        if "EditText" in cls or "Station, neighbourhood" in hint or "ایستگاه، محله" in hint:
            bounds = node.get("bounds") or ""
            parts = bounds.replace("][", ",").replace("[", "").replace("]", "").split(",")
            x1, y1, x2, y2 = map(int, parts)
            adb("shell", "input", "tap", str((x1 + x2) // 2), str((y1 + y2) // 2))
            time.sleep(0.4)
            adb("shell", "input", "text", query.replace(" ", "%s"))
            time.sleep(1.0)
            return
    raise RuntimeError("search field missing: " + str(texts()[:12]))


def main() -> None:
    OUT.mkdir(parents=True, exist_ok=True)
    grant()
    first_run()
    time.sleep(1.5)
    shot("09-live.png")
    print("live", texts()[:16])
    if tap_any("Station, neighbourhood or place…"):
        time.sleep(0.5)
        type_search("Tajrish")
        shot("10-search-tajrish.png")
        print("search tajrish", texts()[:16])
        adb("shell", "input", "keyevent", "4")
        time.sleep(0.4)
    tap_any("Menu")
    time.sleep(0.6)
    tap_any("Station guide")
    time.sleep(1.2)
    shot("11-guide.png")
    print("guide", texts()[:16])
    if tap_any("Search stations…"):
        adb("shell", "input", "text", "Tajrish")
        time.sleep(1.0)
        shot("12-guide-search.png")
        print("guide search", texts()[:16])
    tap_any("Menu")
    time.sleep(0.5)
    tap_any("Settings")
    time.sleep(1.0)
    shot("13-settings.png")
    print("settings", texts()[:20])
    tap_any("Menu")
    time.sleep(0.5)
    tap_any("Profile")
    time.sleep(1.0)
    shot("14-profile.png")
    print("profile", texts()[:20])
    print("done")


if __name__ == "__main__":
    main()

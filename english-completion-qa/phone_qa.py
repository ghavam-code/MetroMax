"""Real-phone English QA. Screenshots only while MetroMax is the top activity."""
from __future__ import annotations

import subprocess
import time
import xml.etree.ElementTree as ET
from pathlib import Path

ADB = r"D:\DevTools\Android\sdk\platform-tools\adb.exe"
OUT = Path(__file__).resolve().parent / "phone"
DUMP = OUT / "_tmp.xml"


def serial() -> str:
    out = subprocess.check_output([ADB, "devices"], text=True)
    phones = [
        line.split()[0]
        for line in out.splitlines()[1:]
        if len(line.split()) >= 2 and line.split()[1] == "device" and not line.split()[0].startswith("emulator-")
    ]
    if len(phones) != 1:
        raise SystemExit(f"expected one phone, found {len(phones)}")
    return phones[0]


SERIAL = serial()


def adb(*args: str) -> subprocess.CompletedProcess:
    return subprocess.run([ADB, "-s", SERIAL, *args], capture_output=True)


def focus_line() -> str:
    out = adb("shell", "dumpsys", "window").stdout.decode("utf-8", "replace")
    for line in out.splitlines():
        if "mCurrentFocus" in line:
            return line
    return ""


def focus_ok(package: str) -> bool:
    return package in focus_line()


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
    for node in dump().iter("node"):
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


def tap_contains(part: str) -> bool:
    for node in dump().iter("node"):
        value = node.get("text") or ""
        if part in value:
            bounds = node.get("bounds") or ""
            pieces = bounds.replace("][", ",").replace("[", "").replace("]", "").split(",")
            x1, y1, x2, y2 = map(int, pieces)
            adb("shell", "input", "tap", str((x1 + x2) // 2), str((y1 + y2) // 2))
            print("tap contains", value)
            return True
    print("missing contains", part, texts()[:12])
    return False


def shot(package: str, name: str) -> None:
    if not focus_ok(package):
        raise RuntimeError(f"{package} is not top before {name}: {focus_line()}")
    adb("shell", "screencap", "-p", "/sdcard/mm-now.png")
    adb("pull", "/sdcard/mm-now.png", str(OUT / name))
    print("shot", name)


def hide() -> None:
    have = texts()
    if "Close" in have or "بستن" in have:
        tap_any("Close", "بستن")
        time.sleep(0.4)
    adb("shell", "input", "keyevent", "66")
    time.sleep(0.3)


def menu() -> None:
    hide()
    have = texts()
    if "Close navigation menu" in have or "بستن منو" in have:
        return
    tap_any("Menu", "منو")
    time.sleep(0.6)


def section(*labels: str) -> None:
    menu()
    have = texts()
    if not any(label in have for label in labels):
        adb("shell", "input", "swipe", "240", "1500", "240", "500", "280")
        time.sleep(0.4)
    tap_any(*labels)
    time.sleep(1.0)


def swipe_up() -> None:
    adb("shell", "input", "swipe", "540", "1600", "540", "500", "280")
    time.sleep(0.35)


def swipe_down() -> None:
    adb("shell", "input", "swipe", "540", "500", "540", "1600", "280")
    time.sleep(0.35)


def until(*labels: str, swipes: int = 14) -> bool:
    for _ in range(swipes):
        have = texts()
        if any(any(label in item for item in have) for label in labels):
            return True
        swipe_up()
    return False


def type_search(query: str) -> None:
    tree = dump()
    for node in tree.iter("node"):
        cls = node.get("class") or ""
        hint = (node.get("text") or "") + (node.get("content-desc") or "")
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


def launch(package: str) -> None:
    adb("shell", "am", "force-stop", package)
    adb("shell", "am", "start", "-n", f"{package}/ir.metromax.ui.MainActivity")
    time.sleep(2.5)


def snapshot_settings(package: str, tag: str) -> None:
    section("Settings", "تنظیمات")
    for _ in range(10):
        swipe_down()
    until("Language", "زبان", "Metro network", "شهر مترو")
    have = texts()
    (OUT / f"{tag}-settings.txt").write_text("\n".join(have), encoding="utf-8")
    print(tag, have[:20])


def user_flow() -> None:
    pkg = "ir.metromax.debug"
    launch(pkg)
    if not focus_ok(pkg):
        raise SystemExit("user debug is not top")
    shot(pkg, "01-user-start.png")
    print("start", texts()[:16])
    snapshot_settings(pkg, "02-user-before")
    shot(pkg, "02-user-settings-before.png")

    # Persian calendar on the version card.
    until("اعتبار این نسخه تا", "This version is valid until")
    shot(pkg, "03-user-fa-date.png")
    print("fa date", [t for t in texts() if "اعتبار" in t or "valid" in t or "نسخه" in t])

    tap_any("English")
    time.sleep(2.5)
    shot(pkg, "04-user-switched-en.png")
    print("after en", texts()[:16])

    section("Live map")
    time.sleep(1.2)
    shot(pkg, "05-user-en-live.png")
    print("live", texts()[:12])
    tap_any("Station, neighbourhood or place…")
    time.sleep(0.4)
    type_search("Tajrish")
    shot(pkg, "06-user-en-search-tajrish.png")
    print("tajrish", texts()[:16])
    hide()

    section("Station guide")
    time.sleep(0.8)
    shot(pkg, "07-user-en-guide.png")
    print("guide", texts()[:16])
    tap_any("Search stations…")
    time.sleep(0.3)
    adb("shell", "input", "text", "Tajrish")
    time.sleep(0.8)
    adb("shell", "input", "keyevent", "66")
    time.sleep(0.4)
    shot(pkg, "08-user-en-guide-search.png")
    print("guide search", texts()[:16])

    snapshot_settings(pkg, "09-user-en")
    until("This version is valid until")
    shot(pkg, "09-user-en-date.png")
    print("en date", [t for t in texts() if "valid" in t or "Version" in t])

    tap_any("Mashhad")
    time.sleep(0.4)
    tap_any("Change city")
    time.sleep(1.5)
    section("Live map")
    tap_any("Station, neighbourhood or place…")
    type_search("Hasheminejad")
    shot(pkg, "10-user-en-mashhad.png")
    print("mashhad", texts()[:16])
    hide()

    snapshot_settings(pkg, "11-user-city")
    tap_any("Tehran and Karaj")
    time.sleep(0.4)
    tap_any("Change city")
    time.sleep(1.5)
    section("Live map")
    tap_any("Station, neighbourhood or place…")
    type_search("Golshahr")
    shot(pkg, "12-user-en-karaj.png")
    print("karaj", texts()[:16])
    hide()
    tap_any("Station, neighbourhood or place…")
    type_search("Azadi Terminal")
    shot(pkg, "13-user-en-brt.png")
    print("brt", texts()[:16])
    hide()
    for _ in range(5):
        tap_any("Zoom in on the map")
        time.sleep(0.25)
    time.sleep(0.8)
    shot(pkg, "14-user-en-zoom.png")
    print("zoom", texts()[:12])

    # Restore Persian, Tehran, original theme later if needed.
    snapshot_settings(pkg, "15-user-restore")
    tap_any("فارسی")
    time.sleep(2.5)
    shot(pkg, "16-user-restored-fa.png")
    print("restored", texts()[:16])
    until("اعتبار این نسخه تا")
    shot(pkg, "17-user-fa-date-after.png")
    print("fa date after", [t for t in texts() if "اعتبار" in t or "نسخه" in t])


def admin_flow() -> None:
    pkg = "ir.metromax.admin.debug"
    launch(pkg)
    if not focus_ok(pkg):
        raise SystemExit("admin debug is not top")
    shot(pkg, "20-admin-start.png")
    print("admin start", texts()[:16])
    snapshot_settings(pkg, "21-admin-before")
    tap_any("English")
    time.sleep(2.5)
    shot(pkg, "22-admin-en.png")
    section("Live map")
    time.sleep(1.0)
    shot(pkg, "23-admin-en-live.png")
    tap_any("Station, neighbourhood or place…")
    type_search("Tajrish")
    shot(pkg, "24-admin-en-search.png")
    print("admin search", texts()[:16])
    hide()
    snapshot_settings(pkg, "25-admin-en")
    until("This version is valid until")
    shot(pkg, "26-admin-en-date.png")
    tap_any("فارسی")
    time.sleep(2.5)
    shot(pkg, "27-admin-restored-fa.png")
    print("admin restored", texts()[:16])


def main() -> None:
    OUT.mkdir(parents=True, exist_ok=True)
    user_flow()
    admin_flow()
    print("done")


if __name__ == "__main__":
    main()

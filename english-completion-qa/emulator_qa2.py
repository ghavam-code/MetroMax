"""Continue emulator English QA: guide detail, settings calendar, other cities, map names."""
from __future__ import annotations

import time

from emulator_qa import (
    OUT,
    PKG,
    adb,
    dump,
    focus_ok,
    shot,
    tap_any,
    texts,
    type_search,
)


def hide_keyboard() -> None:
    adb("shell", "input", "keyevent", "4")
    time.sleep(0.4)


def open_menu() -> None:
    hide_keyboard()
    if "Close navigation menu" in texts():
        return
    tap_any("Menu")
    time.sleep(0.6)


def open_section(label: str) -> None:
    open_menu()
    if not tap_any(label):
        adb("shell", "input", "swipe", "200", "1400", "200", "500", "280")
        time.sleep(0.4)
        tap_any(label)
    time.sleep(1.0)


def tap_contains(part: str) -> bool:
    tree = dump()
    for node in tree.iter("node"):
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


def main() -> None:
    OUT.mkdir(parents=True, exist_ok=True)
    adb("shell", "am", "start", "-n", f"{PKG}/ir.metromax.ui.MainActivity")
    time.sleep(1.5)
    hide_keyboard()
    open_section("Station guide")
    hide_keyboard()
    if tap_any("Search stations…"):
        adb("shell", "input", "text", "Tajrish")
        time.sleep(0.8)
    hide_keyboard()
    shot("15-guide-tajrish-list.png")
    print("guide list", texts()[:18])
    tap_contains("Tajrish")
    time.sleep(1.0)
    hide_keyboard()
    shot("16-guide-tajrish-detail.png")
    print("guide detail", texts()[:20])
    adb("shell", "input", "swipe", "540", "1500", "540", "500", "300")
    time.sleep(0.6)
    shot("17-guide-tajrish-story.png")
    print("story", texts()[:20])

    open_section("Settings")
    shot("18-settings.png")
    print("settings", texts()[:24])
    adb("shell", "input", "swipe", "540", "1600", "540", "400", "300")
    time.sleep(0.5)
    shot("19-settings-scrolled.png")
    print("settings scrolled", texts()[:24])

    open_section("Metro passenger")
    time.sleep(0.8)
    shot("20-profile.png")
    print("profile", texts()[:20])

    open_section("Settings")
    time.sleep(0.6)
    tap_contains("Metro network")
    time.sleep(0.6)
    if not tap_any("Mashhad"):
        tap_contains("Mashhad")
    time.sleep(0.5)
    tap_any("Change city", "OK", "Switch")
    time.sleep(1.5)
    shot("21-city-mashhad.png")
    print("after city", texts()[:16])

    open_section("Live map")
    time.sleep(1.2)
    shot("22-mashhad-live.png")
    print("mashhad live", texts()[:12])
    tap_any("Station, neighbourhood or place…")
    time.sleep(0.4)
    type_search("Hasheminejad")
    time.sleep(0.8)
    shot("23-mashhad-search.png")
    print("mashhad search", texts()[:16])
    hide_keyboard()

    open_section("Settings")
    tap_contains("Metro network")
    time.sleep(0.5)
    tap_any("Isfahan") or tap_contains("Isfahan")
    time.sleep(0.4)
    tap_any("Change city", "OK")
    time.sleep(1.2)
    open_section("Live map")
    tap_any("Station, neighbourhood or place…")
    type_search("Defa")
    time.sleep(0.8)
    shot("24-isfahan-search.png")
    print("isfahan search", texts()[:16])
    hide_keyboard()

    open_section("Settings")
    tap_contains("Metro network")
    time.sleep(0.5)
    tap_any("Shiraz") or tap_contains("Shiraz")
    time.sleep(0.4)
    tap_any("Change city", "OK")
    time.sleep(1.2)
    open_section("Live map")
    tap_any("Station, neighbourhood or place…")
    type_search("Dastgheib")
    time.sleep(0.8)
    shot("25-shiraz-search.png")
    print("shiraz search", texts()[:16])
    hide_keyboard()

    open_section("Settings")
    tap_contains("Metro network")
    time.sleep(0.5)
    tap_any("Tabriz") or tap_contains("Tabriz")
    time.sleep(0.4)
    tap_any("Change city", "OK")
    time.sleep(1.2)
    open_section("Live map")
    tap_any("Station, neighbourhood or place…")
    type_search("El Goli")
    time.sleep(0.8)
    shot("26-tabriz-search.png")
    print("tabriz search", texts()[:16])
    hide_keyboard()

    open_section("Settings")
    tap_contains("Metro network")
    time.sleep(0.5)
    tap_any("Tehran and Karaj") or tap_contains("Tehran")
    time.sleep(0.4)
    tap_any("Change city", "OK")
    time.sleep(1.2)
    open_section("Live map")
    tap_any("Station, neighbourhood or place…")
    type_search("Azadi Terminal")
    time.sleep(0.8)
    shot("27-brt-search.png")
    print("brt search", texts()[:16])
    hide_keyboard()
    tap_any("Azadi Terminal")
    time.sleep(1.2)
    shot("28-brt-focus.png")
    print("done", focus_ok())


if __name__ == "__main__":
    main()

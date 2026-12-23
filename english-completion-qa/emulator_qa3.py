"""Finish emulator English QA: guide detail, calendar, city names, zoomed map."""
from __future__ import annotations

import time

from emulator_qa import OUT, PKG, adb, dump, focus_ok, shot, tap_any, texts, type_search


def hide() -> None:
    have = texts()
    if "Close" in have:
        tap_any("Close")
        time.sleep(0.4)
    # Never press Back: it can leave the app. Dismiss the keyboard with the IME done key.
    adb("shell", "input", "keyevent", "66")
    time.sleep(0.3)


def menu() -> None:
    hide()
    if "Close navigation menu" not in texts():
        tap_any("Menu")
        time.sleep(0.6)


def section(label: str) -> None:
    menu()
    if label not in texts():
        adb("shell", "input", "swipe", "240", "1500", "240", "500", "280")
        time.sleep(0.4)
    tap_any(label)
    time.sleep(1.0)


def swipe_up() -> None:
    adb("shell", "input", "swipe", "540", "1600", "540", "500", "280")
    time.sleep(0.35)


def swipe_down() -> None:
    adb("shell", "input", "swipe", "540", "500", "540", "1600", "280")
    time.sleep(0.35)


def until(*labels: str, swipes: int = 12) -> bool:
    for _ in range(swipes):
        have = texts()
        if any(label in have or any(label in item for item in have) for label in labels):
            return True
        swipe_up()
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


def choose_city(name: str) -> None:
    section("Settings")
    for _ in range(8):
        swipe_down()
    until("Metro network")
    shot(f"30-settings-city-{name.replace(' ', '-')}.png")
    print("city card", texts()[:20])
    tap_any(name) or tap_contains(name)
    time.sleep(0.5)
    tap_any("Change city")
    time.sleep(1.4)


def search_live(query: str, shot_name: str) -> None:
    section("Live map")
    hide()
    tap_any("Station, neighbourhood or place…")
    time.sleep(0.4)
    type_search(query)
    time.sleep(0.8)
    shot(shot_name)
    print(shot_name, texts()[:16])
    hide()


def main() -> None:
    OUT.mkdir(parents=True, exist_ok=True)
    adb("shell", "am", "start", "-n", f"{PKG}/ir.metromax.ui.MainActivity")
    time.sleep(1.2)
    if not focus_ok():
        raise SystemExit("MetroMax is not top")
    hide()
    if not focus_ok():
        raise SystemExit("MetroMax left the foreground")

    section("Station guide")
    time.sleep(0.8)
    shot("31-guide.png")
    print("guide", texts()[:16])
    if "Search stations…" in texts():
        tap_any("Search stations…")
        adb("shell", "input", "text", "Tajrish")
        time.sleep(0.8)
        hide()
    shot("32-guide-tajrish.png")
    print("guide tajrish", texts()[:16])
    tap_contains("Tajrish")
    time.sleep(1.0)
    shot("33-guide-detail.png")
    print("detail", texts()[:20])
    swipe_up()
    shot("34-guide-story.png")
    print("story", texts()[:20])

    section("Settings")
    for _ in range(8):
        swipe_down()
    shot("35-settings-top.png")
    print("settings top", texts()[:16])
    until("This version is valid until", "Language", "Metro network")
    shot("36-settings-calendar.png")
    print("calendar", texts()[:24])

    section("Profile")
    time.sleep(0.6)
    until("Active until", "Pro", "days")
    shot("37-profile-pro.png")
    print("profile", texts()[:20])

    choose_city("Mashhad")
    search_live("Hasheminejad", "38-mashhad.png")
    choose_city("Isfahan")
    search_live("Defa", "39-isfahan.png")
    choose_city("Shiraz")
    search_live("Dastgheib", "40-shiraz.png")
    choose_city("Tabriz")
    search_live("El Goli", "41-tabriz.png")
    choose_city("Tehran and Karaj")
    search_live("Golshahr", "42-karaj.png")

    section("Live map")
    hide()
    for _ in range(6):
        tap_any("Zoom in on the map")
        time.sleep(0.25)
    time.sleep(1.0)
    shot("43-map-zoom.png")
    print("zoom", texts()[:12])
    print("done")


if __name__ == "__main__":
    main()

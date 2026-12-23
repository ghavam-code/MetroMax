"""Capture version-card date, Tajrish guide detail and profile Pro date."""
from __future__ import annotations

import time

from emulator_qa import OUT, PKG, adb, focus_ok, shot, tap_any, texts
from emulator_qa3 import hide, section, swipe_down, swipe_up, tap_contains, until


def main() -> None:
    OUT.mkdir(parents=True, exist_ok=True)
    adb("shell", "am", "start", "-n", f"{PKG}/ir.metromax.ui.MainActivity")
    time.sleep(1.0)
    if not focus_ok():
        raise SystemExit("MetroMax is not top")
    hide()

    section("Settings")
    for _ in range(10):
        swipe_down()
    until("This version is valid until")
    shot("44-version-date.png")
    print("version", texts()[:20])

    section("Station guide")
    time.sleep(0.6)
    tap_any("Search stations…")
    time.sleep(0.3)
    adb("shell", "input", "text", "Tajrish")
    time.sleep(0.8)
    adb("shell", "input", "keyevent", "66")
    time.sleep(0.4)
    tap_contains("Stations")
    time.sleep(0.3)
    tap_contains("Tajrish")
    time.sleep(1.0)
    shot("45-tajrish-station.png")
    print("station", texts()[:20])
    swipe_up()
    shot("46-tajrish-story.png")
    print("story", texts()[:20])

    section("Profile")
    time.sleep(0.6)
    until("Active until", "days of Pro", "valid until")
    shot("47-profile-date.png")
    print("profile", texts()[:20])
    print("done")


if __name__ == "__main__":
    main()

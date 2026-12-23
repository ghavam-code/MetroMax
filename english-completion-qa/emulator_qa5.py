"""Open Tajrish in the station guide and capture the English place cards and story."""
from __future__ import annotations

import time

from emulator_qa import OUT, PKG, adb, dump, focus_ok, shot, tap_any, texts
from emulator_qa3 import hide, section, swipe_up


def tap_station_row() -> bool:
    tree = dump()
    candidates = []
    for node in tree.iter("node"):
        value = node.get("text") or ""
        if value == "Tajrish":
            bounds = node.get("bounds") or ""
            pieces = bounds.replace("][", ",").replace("[", "").replace("]", "").split(",")
            x1, y1, x2, y2 = map(int, pieces)
            candidates.append((y1, (x1 + x2) // 2, (y1 + y2) // 2))
    if not candidates:
        print("no Tajrish row", texts()[:12])
        return False
    # The station card sits below the search field.
    candidates.sort()
    _, x, y = candidates[-1]
    adb("shell", "input", "tap", str(x), str(y))
    print("tap row", x, y)
    return True


def main() -> None:
    OUT.mkdir(parents=True, exist_ok=True)
    adb("shell", "am", "start", "-n", f"{PKG}/ir.metromax.ui.MainActivity")
    time.sleep(1.0)
    if not focus_ok():
        raise SystemExit("MetroMax is not top")
    if "Close navigation menu" in texts():
        tap_any("Station guide")
        time.sleep(0.8)
    else:
        hide()
        section("Station guide")
    time.sleep(0.6)
    # Clear leftover query by tapping the field and replacing text.
    tap_any("Search stations…", "Tajrish", "Tajrishy")
    time.sleep(0.3)
    adb("shell", "input", "keyevent", "123")  # move cursor end
    for _ in range(16):
        adb("shell", "input", "keyevent", "67")  # DEL
    adb("shell", "input", "text", "Tajrish")
    time.sleep(0.8)
    adb("shell", "input", "keyevent", "66")
    time.sleep(0.5)
    shot("48-guide-tajrish-row.png")
    print("row", texts()[:16])
    tap_station_row()
    time.sleep(1.0)
    shot("49-tajrish-places.png")
    print("places", texts()[:20])
    swipe_up()
    swipe_up()
    shot("50-tajrish-story.png")
    print("story", texts()[:20])
    print("done")


if __name__ == "__main__":
    main()

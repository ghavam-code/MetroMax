"""Switch the emulator app language without leaving MetroMax."""
from __future__ import annotations

import sys
import time

from emulator_qa import PKG, adb, focus_ok, tap_any, texts
from emulator_qa3 import hide, section, swipe_down, until


def main() -> None:
    target = sys.argv[1] if len(sys.argv) > 1 else "فارسی"
    adb("shell", "am", "start", "-n", f"{PKG}/ir.metromax.ui.MainActivity")
    time.sleep(1.2)
    if not focus_ok():
        raise SystemExit("MetroMax is not top")
    hide()
    if "Close navigation menu" in texts():
        tap_any("Settings", "تنظیمات")
        time.sleep(0.8)
    else:
        section("Settings" if target == "فارسی" or "Language" in texts() else "تنظیمات")
    for _ in range(10):
        swipe_down()
    until("Language", "زبان", "Metro network", "شبکه مترو")
    print("before", texts()[:16])
    if not tap_any(target):
        raise SystemExit(f"missing {target}")
    time.sleep(2.5)
    print("after", texts()[:16])


if __name__ == "__main__":
    main()

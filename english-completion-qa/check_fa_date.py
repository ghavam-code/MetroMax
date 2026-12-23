"""Confirm Persian settings still show a Jalali version date."""
from __future__ import annotations

import time

from emulator_qa import PKG, adb, focus_ok, texts
from emulator_qa3 import hide, swipe_down, swipe_up, until


def main() -> None:
    adb("shell", "am", "start", "-n", f"{PKG}/ir.metromax.ui.MainActivity")
    time.sleep(1.0)
    if not focus_ok():
        raise SystemExit("MetroMax is not top")
    hide()
    for _ in range(10):
        swipe_down()
    until("اعتبار این نسخه تا", "نسخه")
    have = texts()
    hits = [item for item in have if "اعتبار" in item or "نسخه" in item or "۱۴" in item or "اسفند" in item]
    print("date lines", hits)
    print("all", have[:20])


if __name__ == "__main__":
    main()

"""Capture restored Persian settings dates. Screenshots only while MetroMax is top."""
from __future__ import annotations

import time

from phone_qa import OUT, focus_ok, launch, shot, swipe_up, texts
from phone_qa_rest import ADMIN, USER, settings, wait_live

import phone_qa_rest as rest


def capture(package: str, live_name: str, settings_name: str) -> None:
    rest.PKG = package
    launch(package)
    wait_live(package)
    if not focus_ok(package):
        raise SystemExit(package + " is not top")
    time.sleep(1.2)
    shot(package, live_name)
    print(live_name, texts()[:12])
    settings(package)
    for _ in range(3):
        swipe_up()
    shot(package, settings_name)
    print(settings_name, texts()[:20])
    (OUT / (settings_name.replace(".png", ".txt"))).write_text("\n".join(texts()), encoding="utf-8")


def main() -> None:
    OUT.mkdir(parents=True, exist_ok=True)
    capture(USER, "45-user-fa-live.png", "46-user-fa-settings-after.png")
    capture(ADMIN, "42-admin-fa-live.png", "43-admin-fa-date.png")
    print("done")


if __name__ == "__main__":
    main()

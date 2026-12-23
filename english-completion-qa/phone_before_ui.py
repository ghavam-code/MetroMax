"""Open each Debug edition and record visible city, language and theme labels."""
from __future__ import annotations

import time

from phone_qa import OUT, focus_ok, launch, shot, texts
from phone_qa import section, swipe_down, until


def capture(package: str, tag: str) -> None:
    launch(package)
    if not focus_ok(package):
        raise SystemExit(f"{package} is not top")
    shot(package, f"{tag}-home.png")
    print(tag, "home", texts()[:16])
    section("Settings", "تنظیمات")
    for _ in range(10):
        swipe_down()
    until("Language", "زبان", "Metro network", "شهر مترو")
    have = texts()
    (OUT / f"{tag}-settings.txt").write_text("\n".join(have), encoding="utf-8")
    shot(package, f"{tag}-settings.png")
    print(tag, "settings", have[:20])


def main() -> None:
    OUT.mkdir(parents=True, exist_ok=True)
    capture("ir.metromax.debug", "00-user")
    capture("ir.metromax.admin.debug", "00-admin")
    print("done")


if __name__ == "__main__":
    main()

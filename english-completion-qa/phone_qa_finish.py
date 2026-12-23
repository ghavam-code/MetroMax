"""Confirm both Debug editions are back on Persian, Tehran and Karaj, with Jalali dates."""
from __future__ import annotations

import time

from phone_qa import OUT, focus_ok, launch, shot, texts
from phone_qa_rest import ADMIN, USER, settings, until_visible, wait_live

import phone_qa_rest as rest


def show_date(package: str, shot_name: str) -> None:
    rest.PKG = package
    settings(package)
    until_visible("این نسخه تا", "اعتبار این نسخه تا", "This version is valid until")
    shot(package, shot_name)
    print(shot_name, [t for t in texts() if "نسخه" in t or "valid" in t or "Version" in t or "اسفند" in t])


def confirm(package: str, live_shot: str, settings_shot: str, tag: str) -> None:
    rest.PKG = package
    launch(package)
    wait_live(package)
    if not focus_ok(package):
        raise SystemExit(package + " is not top")
    time.sleep(1.5)
    shot(package, live_shot)
    print(tag + " live", texts()[:16])
    show_date(package, settings_shot)
    have = texts()
    (OUT / f"{tag}-after-settings.txt").write_text("\n".join(have), encoding="utf-8")
    if "فارسی" not in have and "English" in have:
        raise RuntimeError(tag + " language card is not Persian")
    if "تهران و کرج" not in have:
        rest.show("تهران و کرج")
        have = texts()
    if "تهران و کرج" not in have:
        raise RuntimeError(tag + " city is not Tehran and Karaj")
    if not any("اسفند" in item or "این نسخه تا" in item for item in have):
        until_visible("این نسخه تا")
        have = texts()
    if not any("۱۳ اسفند ۱۴۰۵" in item or "اسفند ۱۴۰۵" in item for item in have):
        raise RuntimeError(tag + " Jalali date missing: " + str(have[:20]))
    print(tag + " restored ok")


def main() -> None:
    OUT.mkdir(parents=True, exist_ok=True)
    confirm(USER, "45-user-fa-live.png", "46-user-fa-settings-after.png", "user")
    confirm(ADMIN, "42-admin-fa-live.png", "43-admin-fa-date.png", "admin")
    print("done")


if __name__ == "__main__":
    main()

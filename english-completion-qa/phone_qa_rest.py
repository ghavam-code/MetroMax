"""Finish real-phone English QA after the first pass left the user edition on Mashhad."""
from __future__ import annotations

import time

from phone_qa import (
    OUT,
    dump,
    focus_ok,
    hide,
    launch,
    section,
    shot,
    swipe_down,
    swipe_up,
    tap_any,
    texts,
    type_search,
)

USER = "ir.metromax.debug"
ADMIN = "ir.metromax.admin.debug"


def wait_live(package: str) -> None:
    for _ in range(16):
        if not focus_ok(package):
            time.sleep(0.4)
            continue
        have = texts()
        if "Live" in have or "زنده" in have:
            time.sleep(1.5)
            return
        time.sleep(0.4)
    raise RuntimeError("live map did not appear: " + str(texts()[:12]))


def require(*labels: str) -> None:
    if not tap_any(*labels):
        raise RuntimeError("tap failed: " + " / ".join(labels))


def settings(package: str) -> None:
    section("Settings", "تنظیمات")
    for _ in range(12):
        swipe_down()
    until_visible("Language", "زبان", "Metro network", "شهر مترو")


def until_visible(*labels: str, swipes: int = 16) -> None:
    for _ in range(swipes):
        have = texts()
        if any(label in have for label in labels):
            return
        swipe_up()
    raise RuntimeError("not visible: " + " / ".join(labels) + " have " + str(texts()[:16]))


def show(*labels: str) -> None:
    until_visible(*labels)
    # Keep scrolling while the exact chip is still off the visible dump.
    for _ in range(6):
        have = texts()
        if any(label in have for label in labels):
            return
        swipe_up()
    raise RuntimeError("chip missing: " + " / ".join(labels) + " have " + str(texts()[:20]))


def switch_city(english: str, persian: str) -> None:
    settings(PKG)
    show(english, persian)
    require(english, persian)
    time.sleep(0.5)
    have = texts()
    if "Change city" in have or "تغییر شهر" in have:
        require("Change city", "تغییر شهر")
        time.sleep(1.6)
    time.sleep(0.8)


def switch_language(label: str) -> None:
    show(label)
    require(label)
    time.sleep(2.6)


def search_live(query: str, shot_name: str) -> list[str]:
    hide()
    section("Live map", "نقشه زنده")
    wait_live_current()
    require("Station, neighbourhood or place…", "ایستگاه، محله یا مکان…")
    time.sleep(0.4)
    type_search(query)
    shot(current_pkg(), shot_name)
    found = texts()
    print(shot_name, found[:18])
    hide()
    return found


PKG = USER


def current_pkg() -> str:
    return PKG


def wait_live_current() -> None:
    wait_live(PKG)


def tap_station_row(name: str) -> None:
    tree = dump()
    candidates = []
    for node in tree.iter("node"):
        value = node.get("text") or ""
        if value == name:
            bounds = node.get("bounds") or ""
            pieces = bounds.replace("][", ",").replace("[", "").replace("]", "").split(",")
            x1, y1, x2, y2 = map(int, pieces)
            candidates.append((y1, (x1 + x2) // 2, (y1 + y2) // 2))
    if not candidates:
        raise RuntimeError("no row " + name + " " + str(texts()[:16]))
    candidates.sort()
    _, x, y = candidates[-1]
    from phone_qa import adb

    adb("shell", "input", "tap", str(x), str(y))
    print("tap row", name, x, y)


def user_rest() -> None:
    global PKG
    PKG = USER
    launch(USER)
    wait_live(USER)
    if not focus_ok(USER):
        raise SystemExit("user debug is not top")

    settings(USER)
    if "English" in texts() or "فارسی" in texts():
        pass
    # User edition was left in English on Mashhad.
    switch_language("English")
    switch_city("Tehran and Karaj", "تهران و کرج")
    shot(USER, "30-user-en-tehran-restored.png")
    print("tehran restored", texts()[:20])

    found = search_live("Golshahr", "31-user-en-karaj.png")
    if not any("Golshahr" == item or "Chehel-o-Panj" in item for item in found):
        raise RuntimeError("Karaj English search missed Golshahr")

    found = search_live("Azadi Terminal", "32-user-en-brt.png")
    if not any("Azadi Terminal" in item for item in found):
        raise RuntimeError("BRT English search missed Azadi Terminal")

    hide()
    section("Live map", "نقشه زنده")
    wait_live(USER)
    from phone_qa import adb

    for _ in range(4):
        tap_any("Zoom in on the map")
        time.sleep(0.25)
    time.sleep(1.2)
    shot(USER, "33-user-en-tehran-zoom.png")
    print("zoom", texts()[:16])

    section("Station guide", "معرفی ایستگاه‌ها")
    time.sleep(0.8)
    require("Search stations…", "جستجوی ایستگاه…")
    time.sleep(0.3)
    adb("shell", "input", "text", "Tajrish")
    time.sleep(0.8)
    adb("shell", "input", "keyevent", "66")
    time.sleep(0.5)
    hide()
    time.sleep(0.4)
    shot(USER, "34-user-en-guide-tajrish.png")
    tap_station_row("Tajrish")
    time.sleep(1.0)
    shot(USER, "35-user-en-guide-places.png")
    print("places", texts()[:20])
    swipe_up()
    swipe_up()
    shot(USER, "36-user-en-guide-story.png")
    print("story", texts()[:20])

    for city_en, city_fa, query, name in (
        ("Isfahan", "اصفهان", "Defa", "37-user-en-isfahan.png"),
        ("Shiraz", "شیراز", "Dastgheib", "38-user-en-shiraz.png"),
        ("Tabriz", "تبریز", "El Goli", "39-user-en-tabriz.png"),
    ):
        switch_city(city_en, city_fa)
        search_live(query, name)

    switch_city("Tehran and Karaj", "تهران و کرج")
    settings(USER)
    switch_language("فارسی")
    shot(USER, "40-user-restored-fa.png")
    print("user fa", texts()[:20])
    until_visible("اعتبار این نسخه تا", "این نسخه تا")
    shot(USER, "41-user-fa-date-after.png")
    print("fa date after", [t for t in texts() if "نسخه" in t or "اعتبار" in t or "اسفند" in t])


def admin_confirm() -> None:
    global PKG
    PKG = ADMIN
    launch(ADMIN)
    wait_live(ADMIN)
    shot(ADMIN, "42-admin-fa-live.png")
    print("admin live", texts()[:16])
    settings(ADMIN)
    until_visible("این نسخه تا", "اعتبار این نسخه تا")
    shot(ADMIN, "43-admin-fa-date.png")
    print("admin settings", texts()[:20])
    have = texts()
    if "فارسی" not in have and "English" in have:
        raise RuntimeError("admin language card not Persian")
    if "تهران و کرج" not in have:
        show("تهران و کرج")
    (OUT / "44-admin-after-settings.txt").write_text("\n".join(texts()), encoding="utf-8")


def user_confirm() -> None:
    global PKG
    PKG = USER
    launch(USER)
    wait_live(USER)
    shot(USER, "45-user-fa-live.png")
    print("user live after", texts()[:16])
    settings(USER)
    until_visible("این نسخه تا", "اعتبار این نسخه تا")
    shot(USER, "46-user-fa-settings-after.png")
    print("user settings after", texts()[:20])
    (OUT / "47-user-after-settings.txt").write_text("\n".join(texts()), encoding="utf-8")


def main() -> None:
    OUT.mkdir(parents=True, exist_ok=True)
    user_rest()
    admin_confirm()
    user_confirm()
    print("done")


if __name__ == "__main__":
    main()

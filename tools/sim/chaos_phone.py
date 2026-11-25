"""Breaks things on the phone on purpose and watches how MetroMax copes: location switched off, mobile data and Wi-Fi
switched off, the app's process killed. Every switch is put back at the end (also when the script is stopped).

Start a ride in the app first (tracking running), then:

    python tools/sim/chaos_phone.py --list
    python tools/sim/chaos_phone.py location          # location off for 70 s: a notice after ~5 s, repeated every ~30 s
    python tools/sim/chaos_phone.py network           # data and Wi-Fi off for 60 s: the app must stay alive
    python tools/sim/chaos_phone.py kill              # the app's process killed: does the foreground service come back?
    python tools/sim/chaos_phone.py all

No screenshots are taken; the notices are read from the notification list. Package: --package ir.metromax (or
ir.metromax.admin).
"""
import argparse
import re
import sys
import time
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import adb_ui as ui  # noqa: E402

LOCATION_NOTICE = "موقعیت مکانی گوشی خاموش است"


def sh(*args: str) -> str:
    return ui.adb("shell", *args)


def pid_of(package: str) -> str:
    return sh("pidof", package).strip().split(" ")[0]


def notice_posts(package: str, text: str) -> int:
    """How many notifications of the app currently show [text] (the list only holds what is posted now)."""
    return len(re.findall(re.escape(text), sh("dumpsys", "notification", "--noredact")))


def set_location(on: bool) -> None:
    sh("cmd", "location", "set-location-enabled", "true" if on else "false")


def set_network(on: bool) -> None:
    word = "enable" if on else "disable"
    sh("svc", "data", word)
    sh("svc", "wifi", word)


def verdict(ok: bool, text: str) -> bool:
    print(("PASS  " if ok else "FAIL  ") + text)
    return ok


def scenario_location(package: str) -> bool:
    print("location off for 70 s ...")
    set_location(False)
    try:
        time.sleep(9)
        first = notice_posts(package, LOCATION_NOTICE) > 0
        time.sleep(61)
        alive = bool(pid_of(package))
    finally:
        set_location(True)
    time.sleep(6)
    cleared = notice_posts(package, LOCATION_NOTICE) == 0
    return all([verdict(first, "a notice appeared within ~9 s of switching location off"),
                verdict(alive, "the app kept running while location was off"),
                verdict(cleared, "the notice went away after location was switched back on")])


def scenario_network(package: str) -> bool:
    print("mobile data and Wi-Fi off for 60 s ...")
    before = pid_of(package)
    set_network(False)
    try:
        time.sleep(60)
        alive = pid_of(package) == before and bool(before)
    finally:
        set_network(True)
    return verdict(alive, "the app process survived a minute without any network (same pid)")


def scenario_kill(package: str) -> bool:
    before = pid_of(package)
    if not before:
        return verdict(False, "the app is not running: start tracking first")
    print(f"killing pid {before} ...")
    sh("am", "kill", package)            # like the system reclaiming it; the foreground service is restarted by Android
    time.sleep(20)
    after = pid_of(package)
    return verdict(bool(after) and after != before, f"the app came back after being killed (pid {before} -> {after or 'none'})")


SCENARIOS = {"location": scenario_location, "network": scenario_network, "kill": scenario_kill}


def main(argv=None) -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("scenario", nargs="?", choices=[*SCENARIOS, "all"])
    parser.add_argument("--package", default="ir.metromax")
    parser.add_argument("--list", action="store_true")
    args = parser.parse_args(argv)
    if args.list or not args.scenario:
        print("scenarios:", ", ".join([*SCENARIOS, "all"]))
        return 0
    if "device" not in ui.adb("devices"):
        print("no phone connected over adb")
        return 2
    chosen = list(SCENARIOS) if args.scenario == "all" else [args.scenario]
    results = [SCENARIOS[name](args.package) for name in chosen]
    return 0 if all(results) else 1


if __name__ == "__main__":
    sys.exit(main())

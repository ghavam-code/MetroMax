"""Sample MetroMax resource use on one named device. Does not start a trip or change phone settings.

USB charging makes battery percent unreliable; this records CPU, PSS, GPS registrations and
whether the device is plugged in, so a later report can separate direct drain from proxies.
"""
from __future__ import annotations

import argparse
import json
import os
import re
import subprocess
import time
from pathlib import Path

DEFAULT_ADB = Path(r"D:\DevTools\Android\sdk\platform-tools\adb.exe")


def adb(binary: str, serial: str, *args: str) -> str:
    return subprocess.run(
        [binary, "-s", serial, *args], capture_output=True, text=True, encoding="utf-8", errors="replace"
    ).stdout


def battery(binary: str, serial: str) -> dict:
    text = adb(binary, serial, "shell", "dumpsys", "battery")
    def flag(name: str) -> bool:
        match = re.search(rf"{name}: (\w+)", text)
        return bool(match and match.group(1).lower() == "true")
    level = re.search(r"level: (\d+)", text)
    status = re.search(r"status: (\d+)", text)
    return {
        "usb": flag("USB powered"),
        "ac": flag("AC powered"),
        "level": int(level.group(1)) if level else None,
        "status": int(status.group(1)) if status else None,
        "direct_percent_valid": not (flag("USB powered") or flag("AC powered")),
    }


def gps_lines(binary: str, serial: str, package: str) -> list[str]:
    text = adb(binary, serial, "shell", "dumpsys", "location")
    return [line.strip() for line in text.splitlines() if package in line][-12:]


def sample(binary: str, serial: str, package: str, seconds: int) -> dict:
    pid = adb(binary, serial, "shell", "pidof", package).strip().split(" ")[0]
    before = battery(binary, serial)
    time.sleep(seconds)
    mem = adb(binary, serial, "shell", "dumpsys", "meminfo", package)
    pss = re.search(r"TOTAL PSS:\s+(\d+)", mem)
    after = battery(binary, serial)
    return {
        "seconds": seconds,
        "pid": pid,
        "pss_kb": int(pss.group(1)) if pss else None,
        "battery_before": before,
        "battery_after": after,
        "gps": gps_lines(binary, serial, package),
        "direct_percent_valid": before["direct_percent_valid"] and after["direct_percent_valid"],
    }


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True)
    parser.add_argument("--adb", default=str(DEFAULT_ADB if DEFAULT_ADB.is_file() else "adb"))
    parser.add_argument("--admin", action="store_true")
    parser.add_argument("--seconds", type=int, default=60)
    parser.add_argument("--scenario", required=True)
    args = parser.parse_args()
    package = "ir.metromax.admin.debug" if args.admin else "ir.metromax.debug"
    print(json.dumps(dict(scenario=args.scenario, **sample(args.adb, args.serial, package, args.seconds))))


if __name__ == "__main__":
    main()

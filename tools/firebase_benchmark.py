"""Compare offline Debug startup with and without the SDK on MetroMonitorQA only."""
import argparse
import json
import re
import statistics
import subprocess
import time
from pathlib import Path

import perf_phone as perf


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--adb", default=perf.ui.ADB)
    parser.add_argument("--serial", required=True)
    parser.add_argument("--off", type=Path, required=True)
    parser.add_argument("--check", type=Path, required=True)
    parser.add_argument("--runs", type=int, default=3)
    args = parser.parse_args()
    if not args.serial.startswith("emulator-") or args.runs < 1:
        parser.error("Use an isolated emulator and a positive run count")
    perf.ui.ADB = args.adb
    perf.ui.env["ANDROID_SERIAL"] = args.serial
    perf.PKG = "ir.metromax.debug"

    def adb(*cmd):
        return subprocess.check_output([args.adb, "-s", args.serial, *cmd], timeout=120, text=True,
                                       encoding="utf-8", errors="replace")

    def guard():
        if (adb("emu", "avd", "name").splitlines()[0] != "MetroMonitorQA"
                or adb("shell", "settings", "get", "global", "airplane_mode_on").strip() != "1"
                or "Active default network: none" not in adb("shell", "dumpsys", "connectivity")):
            parser.error("Requires offline MetroMonitorQA in airplane mode")

    def launch():
        adb("shell", "am", "force-stop", perf.PKG)
        launch = adb("shell", "am", "start", "-W", "-n", perf.PKG + "/ir.metromax.ui.MainActivity")
        match = re.search(r"TotalTime: (\d+)", launch)
        if not match or "Status: ok" not in launch:
            raise RuntimeError("Cold start failed")
        return int(match[1])

    rows = {"off": [], "check": []}
    for i in range(args.runs):
        for label in (("off", "check") if i % 2 == 0 else ("check", "off")):
            guard()
            if "Success" not in adb("install", "-r", str(getattr(args, label))):
                raise RuntimeError("Install failed")
            launch()
            time.sleep(12)
            elapsed = launch()
            time.sleep(8)
            if not perf.top_is_app():
                raise RuntimeError("Unexpected foreground")
            sample = perf.sample(8)
            adb("shell", "input", "keyevent", "HOME")
            time.sleep(2)
            background = perf.sample(5)
            warm = adb("shell", "am", "start", "-W", "-n", perf.PKG + "/ir.metromax.ui.MainActivity")
            timing = re.search(r"TotalTime: (\d+)", warm)
            rows[label].append([elapsed, sample["pss_kb"], sample["cpu_pct"], sample["java_kb"],
                                sample["native_kb"], sample["jank_pct"], background["cpu_pct"],
                                int(timing[1]) if timing else None])
            adb("shell", "am", "force-stop", perf.PKG)
    def median(values):
        present = [v for v in values if v is not None]
        return statistics.median(present) if len(present) == args.runs else None

    print(json.dumps({"columns": ["cold_ms", "pss_kb", "cpu_pct", "java_kb", "native_kb", "jank_pct",
                                  "background_cpu_pct", "resume_ms"], "runs": rows,
                      "medians": {k: list(map(median, zip(*v))) for k, v in rows.items()}}))


if __name__ == "__main__":
    main()

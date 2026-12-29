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
    parser.add_argument("--four", action="store_true", help="Require the isolated benchmark.ps1 fixture")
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

    modes = ["off", "check", "crash", "both"] if args.four else ["off", "check"]
    rows = {key: [] for key in modes}
    for i in range(args.runs):
        for label in (modes if i % 2 == 0 else reversed(modes)):
            guard()
            if "Success" not in adb("install", "-r", str(args.off if label == "off" else args.check)):
                raise RuntimeError("Install failed")
            if args.four:
                adb("shell", "am", "force-stop", perf.PKG)
                adb("shell", f"run-as {perf.PKG} sh -c 'mkdir -p files && echo {label} > files/qa-mode'")
                if "android.permission.INTERNET" in adb("shell", "dumpsys", "package", perf.PKG):
                    raise RuntimeError("Not the offline benchmark APK")
            launch()
            time.sleep(12)
            elapsed = launch()
            time.sleep(8)
            if not perf.top_is_app():
                raise RuntimeError("Unexpected foreground")
            if args.four and label != "off":
                process = adb("shell", "pidof", perf.PKG).strip()
                logs = adb("logcat", "-d", "--pid=" + process, "-s", "MetroMonitor:I")
                expected = f"QA mode={label} active={str(label != 'check').lower()} perf={str(label == 'both').lower()}"
                if expected not in logs:
                    raise RuntimeError("Benchmark switch not confirmed for " + label)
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

# -*- coding: utf-8 -*-
"""Instrumented tests on the disposable emulator only."""
import os
import subprocess
import sys

ADB = r"D:\DevTools\Android\sdk\platform-tools\adb.exe"
SERIAL = "emulator-5580"
ROOT = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(ROOT, "benchmarks", "raw")
os.makedirs(OUT, exist_ok=True)

CASES = [
    ("user", "ir.metromax.debug.test/androidx.test.runner.AndroidJUnitRunner",
     "ir.metromax.CityPinsTest", ["-e", "disposable", "true"]),
    ("user", "ir.metromax.debug.test/androidx.test.runner.AndroidJUnitRunner",
     "ir.metromax.ui.map.LiveFollowCameraTest", []),
    ("user", "ir.metromax.debug.test/androidx.test.runner.AndroidJUnitRunner",
     "ir.metromax.ui.map.LiveFollowTest", []),
    ("user", "ir.metromax.debug.test/androidx.test.runner.AndroidJUnitRunner",
     "ir.metromax.ui.LiveSearchTest", []),
    ("user", "ir.metromax.debug.test/androidx.test.runner.AndroidJUnitRunner",
     "ir.metromax.ui.map.MapControlBoundsTest", []),
    ("user", "ir.metromax.debug.test/androidx.test.runner.AndroidJUnitRunner",
     "ir.metromax.ui.intro.LanguageScreenTest", []),
    ("user", "ir.metromax.debug.test/androidx.test.runner.AndroidJUnitRunner",
     "ir.metromax.ui.LanguageCoverTest", []),
    ("user", "ir.metromax.debug.test/androidx.test.runner.AndroidJUnitRunner",
     "ir.metromax.AppNameLocaleTest", []),
]


def main():
    failed = []
    for edition, runner, cls, extra in CASES:
        name = cls.rsplit(".", 1)[-1]
        print("RUN", name, flush=True)
        cmd = [ADB, "-s", SERIAL, "shell", "am", "instrument", "-w", "-e", "class", cls, *extra, runner]
        result = subprocess.run(cmd, capture_output=True)
        text = (result.stdout + result.stderr).decode("utf-8", "replace")
        path = os.path.join(OUT, f"emu-{name}.txt")
        open(path, "w", encoding="utf-8").write(text)
        ok = "FAILURES!!!" not in text and "OK (" in text
        print("PASS" if ok else "FAIL", name, flush=True)
        if not ok:
            failed.append(name)
            print(text[-1500:], flush=True)
    if failed:
        print("FAILED", ",".join(failed))
        raise SystemExit(1)
    print("ALL_OK")


if __name__ == "__main__":
    main()

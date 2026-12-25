# -*- coding: utf-8 -*-
import os
import subprocess

ADB = r"D:\DevTools\Android\sdk\platform-tools\adb.exe"
SERIAL = "emulator-5580"
ROOT = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(ROOT, "benchmarks", "raw")
RUNNER = "ir.metromax.debug.test/androidx.test.runner.AndroidJUnitRunner"
CASES = [
    "ir.metromax.ui.map.LiveFollowTest",
    "ir.metromax.AppNameLocaleTest",
]


def main():
    failed = []
    for cls in CASES:
        name = cls.rsplit(".", 1)[-1]
        print("RUN", name, flush=True)
        result = subprocess.run(
            [ADB, "-s", SERIAL, "shell", "am", "instrument", "-w", "-e", "class", cls, RUNNER],
            capture_output=True,
        )
        text = (result.stdout + result.stderr).decode("utf-8", "replace")
        open(os.path.join(OUT, f"emu-{name}.txt"), "w", encoding="utf-8").write(text)
        ok = "FAILURES!!!" not in text and "OK (" in text
        print("PASS" if ok else "FAIL", name, flush=True)
        if not ok:
            failed.append(name)
            print(text[-1200:], flush=True)
    raise SystemExit(1 if failed else 0)


if __name__ == "__main__":
    main()

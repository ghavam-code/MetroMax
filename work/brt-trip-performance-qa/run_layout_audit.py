# -*- coding: utf-8 -*-
"""Full LayoutAudit on the disposable emulator. language=fa|en."""
import os
import subprocess
import sys

ADB = r"D:\DevTools\Android\sdk\platform-tools\adb.exe"
SERIAL = "emulator-5580"
ROOT = os.path.dirname(os.path.abspath(__file__))
LANG = sys.argv[1]
PKG = "ir.metromax.debug"
RUNNER = "ir.metromax.debug.test/androidx.test.runner.AndroidJUnitRunner"


def adb(*args):
    return subprocess.run([ADB, "-s", SERIAL, *args], capture_output=True)


def main():
    cmd = [
        ADB, "-s", SERIAL, "shell", "am", "instrument", "-w",
        "-e", "class", "ir.metromax.ui.LayoutAuditTest",
        "-e", "language", LANG,
        RUNNER,
    ]
    result = subprocess.run(cmd, capture_output=True)
    text = (result.stdout + result.stderr).decode("utf-8", "replace")
    open(os.path.join(ROOT, f"layout-audit-{LANG}-run.txt"), "w", encoding="utf-8").write(text)
    report = adb("shell", "run-as", PKG, "cat", "files/audit/report.txt")
    body = report.stdout.decode("utf-8", "replace")
    open(os.path.join(ROOT, f"layout-audit-{LANG}.txt"), "w", encoding="utf-8").write(body)
    print(text[-800:])
    print("REPORT_BYTES", len(body))
    if "FAILURES!!!" in text or "OK (" not in text:
        raise SystemExit(1)


if __name__ == "__main__":
    main()

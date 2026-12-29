"""Run synthetic reports on an owner-approved disposable emulator only, before any personal login."""
import argparse
import subprocess
import time
from pathlib import Path


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True)
    parser.add_argument("--synthetic", action="store_true", required=True)
    args = parser.parse_args()
    if not args.serial.startswith("emulator-"):
        parser.error("Disposable emulator required")

    def adb(*command):
        return subprocess.check_output(["adb", "-s", args.serial, *command], timeout=120,
                                       encoding="utf-8", errors="replace", stderr=subprocess.DEVNULL)

    if adb("emu", "avd", "name").splitlines()[0] != "MetroOnline166":
        parser.error("Use MetroOnline166 only")
    app = "ir.metromax.debug"
    if "versionCode=166 " not in adb("shell", "dumpsys", "package", app):
        parser.error("Use passenger Debug 166")
    runner = Path("android/app/build/outputs/apk/androidTest/user/debug/app-user-debug-androidTest.apk")
    if "Success" not in adb("install", "-r", "-t", str(runner)):
        raise RuntimeError("Runner installation failed")
    for phase in ("trace", "fatal"):
        output = adb("shell", "am", "instrument", "-w", "-e", "class", "ir.metromax.FirebaseProbeTest",
                     "-e", "metroFirebaseProbe", phase, app + ".test/androidx.test.runner.AndroidJUnitRunner")
        if phase == "trace":
            if "OK (1 test)" not in output or "ignored" in output.lower():
                raise RuntimeError("Trace not confirmed, inspect test settings and SDK readiness")
            print("Nonfatal and trace invoked", flush=True)
            time.sleep(5)
        elif "Process crashed" not in output and "Process died" not in output:
            raise RuntimeError("Unexpected fatal probe result")
    time.sleep(3)
    response = adb("shell", "am", "start", "-W", "-n", app + "/ir.metromax.ui.MainActivity")
    if "Status: ok" not in response:
        raise RuntimeError("Restart failed")
    print("Process exit and restart observed. Check console independently.")


if __name__ == "__main__":
    main()

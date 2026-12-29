"""Run synthetic reports on an owner-approved disposable emulator only, before any personal login."""
import argparse
import hashlib
import re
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
    build = (Path(__file__).resolve().parents[1] / "android/app/build.gradle.kts").read_text(encoding="utf-8")
    code = re.search(r"versionCode\s*=\s*(\d+)", build).group(1)
    if f"versionCode={code} " not in adb("shell", "dumpsys", "package", app):
        parser.error(f"Use passenger Debug {code}")
    runner = Path("android/app/build/outputs/apk/androidTest/user/debug/app-user-debug-androidTest.apk")
    # Avoid a package manager restart on slow AVDs when the exact runner is installed.
    installed = adb("shell", "pm", "list", "packages", app + ".test")
    matches = False
    if "package:" + app + ".test" in installed.splitlines():
        path = adb("shell", "pm", "path", app + ".test").splitlines()[0].removeprefix("package:")
        matches = adb("shell", "sha256sum", path).split()[0] == hashlib.sha256(runner.read_bytes()).hexdigest()
    if not matches and "Success" not in adb("install", "-r", "-t", str(runner)):
        raise RuntimeError("Runner installation failed")
    for phase in ("trace", "fatal"):
        output = adb("shell", "am", "instrument", "-w", "-e", "class", "ir.metromax.FirebaseProbeTest",
                     "-e", "metroFirebaseProbe", phase, app + ".test/androidx.test.runner.AndroidJUnitRunner")
        if phase == "trace":
            if "OK (1 test)" not in output or "ignored" in output.lower():
                print("probe line", re.findall(r"FirebaseProbeTest.kt:(\d+)", output)[:2])
                print("failure", [s for s in ("ANR", "Process died", "Process crashed", "TimeoutCancellationException",
                                             "NoSuchMethodError", "ClassNotFoundException") if s in output])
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

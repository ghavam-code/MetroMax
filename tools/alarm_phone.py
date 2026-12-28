"""Sample the vibration-only controller instrumentation on the authorized Honor with screen asleep."""
import argparse
import json
import re
import subprocess
import time

PACKAGE = "ir.metromax.debug"
TEST = "ir.metromax.notify.AlarmStopRegressionTest#holdUntilControllerStopAlarm"


def state(report):
    flags = re.findall(r"mIsVibrating=(true|false)", report)
    if not flags:
        raise RuntimeError("No hardware state")
    return "true" in flags


def run(adb, serial):
    base = [adb, "-s", serial, "shell"]

    def read(*args):
        return subprocess.check_output(base + list(args), timeout=12).decode(errors="replace")

    if read("getprop", "ro.product.model").strip() != "ALT-LX2":
        raise RuntimeError("Unexpected device")
    if "TrackingService" in read("dumpsys", "activity", "services", PACKAGE):
        raise RuntimeError("Trip service running")
    if "mWakefulness=Asleep" not in read("dumpsys", "power") or state(read("dumpsys", "vibrator_manager")):
        raise RuntimeError("Need a sleeping, idle device")
    command = base + ["am", "instrument", "-w", "-e", "class", TEST,
                      PACKAGE + ".test/androidx.test.runner.AndroidJUnitRunner"]
    with subprocess.Popen(command, stdout=subprocess.PIPE, stderr=subprocess.STDOUT) as test:
        start = time.monotonic()
        observed = None
        while time.monotonic() - start < 12 and test.poll() is None:
            if state(read("dumpsys", "vibrator_manager")):
                observed = time.monotonic()
                break
            time.sleep(.15)
        if observed is None:
            raise RuntimeError("Initial vibration not observed")
        checks = {}
        for seconds in (5, 15, 30):
            # AlarmStopRegressionTest holds the waveform four seconds before controller cancellation.
            time.sleep(max(0, observed + 4 + seconds - time.monotonic()))
            checks[seconds] = dict(vibrating=state(read("dumpsys", "vibrator_manager")),
                                   asleep="mWakefulness=Asleep" in read("dumpsys", "power"),
                                   test_active=test.poll() is None)
        output = test.communicate(timeout=50)[0]
        print(json.dumps(checks))
        if b"OK (1 test)" not in output or not all(
                v["asleep"] and not v["vibrating"] and v["test_active"] for v in checks.values()):
            raise RuntimeError("Stop not confirmed throughout the requested window")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--adb", default="adb")
    parser.add_argument("--serial", required=True)
    args = parser.parse_args()
    run(args.adb, args.serial)

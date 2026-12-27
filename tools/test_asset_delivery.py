"""Exercise private delivery and restart on an explicitly selected disposable emulator."""
import argparse
from pathlib import Path
import re
import subprocess

APP = "ir.metromax.debug"
RUNNER = APP + ".test/androidx.test.runner.AndroidJUnitRunner"


def run(adb, serial, package):
    if not re.fullmatch(r"emulator-[0-9]+", serial):
        raise ValueError("A disposable emulator is required")
    command = [adb, "-s", serial]
    if subprocess.check_output(command + ["shell", "getprop", "ro.kernel.qemu"]).strip() != b"1":
        raise ValueError("Not an emulator")
    if not re.fullmatch(r"guide@(stories|attractions)\.json\.mma", package.name):
        raise ValueError("Select one signed guide fixture")
    name = package.stem.replace("@", "/")
    target = ["run-as", APP]
    try:
        subprocess.run(command + ["shell", "-T", *target, "sh", "-c", "'cat > cache/delivery.mma'"],
                       input=package.read_bytes(), check=True, timeout=30)
        size = subprocess.check_output(command + ["shell", *target, "stat", "-c", "%s", "cache/delivery.mma"])
        if int(size) != package.stat().st_size:
            raise RuntimeError("Incomplete transfer")
        for phase in ("false", "true"):
            result = subprocess.run(command + ["shell", "am", "instrument", "-w", "-e", "disposable", "true",
                                    "-e", "asset", name, "-e", "reopen", phase,
                                    "-e", "class", "ir.metromax.data.reference.AssetDeliveryTest", RUNNER],
                                    check=True, capture_output=True, timeout=120)
            if b"OK (1 test)" not in result.stdout:
                lines = result.stdout.decode(errors="replace").splitlines()
                print([line for line in lines if "AssetDeliveryTest.kt:" in line])
                raise RuntimeError("Instrumentation failed at reopen=" + phase)
            print("Passed reopen=" + phase)
    finally:
        subprocess.run(command + ["shell", *target, "rm", "-f", "cache/delivery.mma"], check=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--adb", default="adb")
    parser.add_argument("--serial", required=True)
    parser.add_argument("package", type=Path)
    args = parser.parse_args()
    run(args.adb, args.serial, args.package)

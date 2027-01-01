"""Run synthetic Android transport and expiry tests on a dedicated disconnected Metro182QA emulator."""
import argparse
import base64
from pathlib import Path
import ssl
import subprocess

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("folder", type=Path)
parser.add_argument("--serial", required=True)
args = parser.parse_args()


def adb(*command):
    return subprocess.check_output(["adb", "-s", args.serial, *command], timeout=120).decode("utf8", "replace")


if not args.serial.startswith("emulator-") or adb("emu", "avd", "name").splitlines()[0] != "Metro182QA":
    parser.error("Use a disposable Metro182QA emulator only")
if adb("shell", "settings", "get", "global", "airplane_mode_on").strip() != "1" or \
        adb("shell", "settings", "get", "global", "wifi_on").strip() != "0":
    parser.error("Disable radios on the disposable emulator first")
ca = args.folder / "app182qa/src/main/res/raw/probe_ca.pem"
encoded = base64.b64encode(ssl.PEM_cert_to_DER_cert(ca.read_text())).decode()
root = Path(__file__).resolve().parents[2] / "android/app/build/outputs/apk"
adb("reverse", "tcp:8412", "tcp:8412")
for apk in ("admin/debug/app-admin-debug.apk", "androidTest/admin/debug/app-admin-debug-androidTest.apk"):
    if "Success" not in adb("install", "-r", str(root / apk)):
        raise RuntimeError("installation failed")
tests = "ir.metromax.chat.TrainExpiry182Test,ir.metromax.online.Upload182Test"
result = adb("shell", "am", "instrument", "-w", "-e", "fixture", "Metro182QA", "-e", "ca", encoded,
             "-e", "class", tests, "ir.metromax.admin.debug.test/androidx.test.runner.AndroidJUnitRunner")
print(result)
if "OK (2 tests)" not in result or "INSTRUMENTATION_FAILED" in result:
    raise SystemExit(1)

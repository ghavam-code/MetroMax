"""Read one MetroMax download through a specific ADB transport without persisting it."""
import re
import subprocess


def pull(serial=None, name=None):
    """Reject ambiguous transports and shell metacharacters in remote file names."""
    devices = [line.split()[0] for line in subprocess.check_output(
        ["adb", "devices"], text=True).splitlines() if line.endswith("\tdevice")]
    if serial is None and len(devices) == 1:
        serial = devices[0]
    if serial not in devices:
        raise ValueError("گوشی مجاز پیدا نشد یا باید --serial را مشخص کنید.")
    adb = ["adb", "-s", serial, "exec-out"]
    listing = subprocess.run(adb + ["ls -1t /sdcard/Download/metromax-*.json"],
                             capture_output=True).stdout.decode(errors="replace").splitlines()
    for path in listing:
        if re.fullmatch(r"/sdcard/Download/metromax-[a-zA-Z0-9_-]+\.json", path):
            if name is None or path.split("/")[-1] == name:
                return subprocess.check_output(adb + ["cat", path], stderr=subprocess.DEVNULL)
    raise ValueError("فایل خروجی مترومکس در Downloads پیدا نشد.")

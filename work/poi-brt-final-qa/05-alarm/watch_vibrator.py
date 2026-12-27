"""Watch Honor vibrator hardware around an instrumented alarm stop. Device-specific."""
import subprocess
import sys
import time
from datetime import datetime
from pathlib import Path

ADB = r"D:\DevTools\Android\sdk\platform-tools\adb.exe"
SERIAL = "A9SSBB4B12109658"
PKG_TEST = "ir.metromax.debug.test/androidx.test.runner.AndroidJUnitRunner"
OUT = Path(__file__).resolve().parent


def adb(*args: str) -> str:
    return subprocess.run(
        [ADB, "-s", SERIAL, *args],
        capture_output=True,
        text=True,
        encoding="utf-8",
        errors="replace",
    ).stdout


def snapshot(name: str) -> dict:
    raw = adb("shell", "dumpsys", "vibrator_manager")
    vibrating = "mIsVibrating=true" in raw
    current_null = True
    lines = raw.splitlines()
    for i, line in enumerate(lines):
        if line.strip() == "mCurrentVibration:":
            nxt = lines[i + 1].strip() if i + 1 < len(lines) else ""
            current_null = nxt == "null"
            break
    metro = [ln.strip() for ln in lines if "ir.metromax.debug" in ln and "createTime:" in ln]
    last = metro[-1] if metro else ""
    stamp = datetime.now().strftime("%Y-%m-%d %H:%M:%S")
    path = OUT / name
    path.write_text(
        f"HOST_TIME {stamp}\nvibrating={vibrating}\ncurrent_null={current_null}\nlast_metro={last}\n",
        encoding="utf-8",
    )
    print(f"{name} vibrating={vibrating} current_null={current_null}")
    if last:
        print("  ", last[:220])
    return {"vibrating": vibrating, "current_null": current_null, "last": last}


def wait_vibrating(timeout=12.0) -> bool:
    t0 = time.time()
    while time.time() - t0 < timeout:
        snap = snapshot("wait-ringing.txt")
        if snap["vibrating"] or not snap["current_null"]:
            return True
        time.sleep(0.4)
    return False


def main() -> int:
    method = sys.argv[1] if len(sys.argv) > 1 else "holdUntilControllerStopAlarm"
    tag = "controller" if "Controller" in method else "service"
    proc = subprocess.Popen(
        [
            ADB, "-s", SERIAL, "shell", "am", "instrument", "-w",
            "-e", "class", f"ir.metromax.notify.AlarmStopRegressionTest#{method}",
            PKG_TEST,
        ],
        stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT,
        text=True,
        encoding="utf-8",
        errors="replace",
    )
    ringing = wait_vibrating()
    snapshot(f"{tag}-while-ringing.txt")
    if not ringing:
        print("BLOCKED: hardware never started vibrating")
        proc.wait(timeout=50)
        print(proc.stdout.read() if proc.stdout else "")
        return 2
    stopped = False
    t_stop = None
    deadline = time.time() + 12
    while time.time() < deadline:
        snap = snapshot(f"{tag}-poll-stop.txt")
        if not snap["vibrating"] and snap["current_null"]:
            stopped = True
            t_stop = time.time()
            break
        time.sleep(0.3)
    snapshot(f"{tag}-at-stop.txt")
    if not stopped:
        print("FAIL: vibration still running after hold window")
        proc.wait(timeout=50)
        print(proc.stdout.read() if proc.stdout else "")
        return 1
    for wait, label in ((5, "t5"), (10, "t15"), (15, "t30")):
        time.sleep(wait)
        snap = snapshot(f"{tag}-{label}.txt")
        if snap["vibrating"] or not snap["current_null"]:
            print(f"FAIL: vibration returned at {label}")
            proc.wait(timeout=50)
            return 1
    out, _ = proc.communicate(timeout=20)
    (OUT / f"{tag}-instrument.txt").write_text(out, encoding="utf-8")
    print(out)
    print(f"elapsed_after_stop={time.time() - t_stop:.1f}s")
    return 0 if "OK (1 test)" in out else 1


if __name__ == "__main__":
    sys.exit(main())

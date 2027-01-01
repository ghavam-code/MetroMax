"""Opt-in real upgrade checks on isolated MetroLogin test AVDs only. Never log inputs or shell credentials."""
import argparse
from pathlib import Path
import subprocess
import time

ROOT = Path(__file__).resolve().parents[1]
QA = ROOT / "work/release-readiness-163-qa"
APK = ROOT / "android/app/build/outputs/apk"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True)
    parser.add_argument("--from-code", type=int, choices=(166, 170, 171), default=166)
    parser.add_argument("--edition", choices=["user", "admin"], required=True)
    parser.add_argument("stage", choices=["prepare", "login", "save", "baseline", "upgrade", "offline", "online"])
    args = parser.parse_args()
    if not args.serial.startswith("emulator-"):
        parser.error("Disposable emulator only")
    command = ["adb", "-s", args.serial]

    def adb(*parts, payload=None):
        result = subprocess.run([*command, *parts], input=payload, capture_output=True, timeout=180)
        if result.returncode:
            raise RuntimeError("ADB operation failed: " + parts[0])
        return result.stdout

    expected = f"MetroLogin{args.from_code + 1}".encode()
    if adb("emu", "avd", "name").splitlines()[0] != expected:
        parser.error("Wrong AVD")
    pkg = "ir.metromax.admin.debug" if args.edition == "admin" else "ir.metromax.debug"
    stage = args.stage
    runner = APK / "androidTest" / args.edition / "debug" / f"app-{args.edition}-debug-androidTest.apk"
    if stage == "prepare":
        if adb("shell", "pm", "list", "packages", pkg).strip():
            parser.error("Requires fresh package")
        previous = (QA / (pkg + "-166.apk") if args.from_code == 166 else
                    ROOT / "dist" / ("MetroMax-" + ("Admin-" if args.edition == "admin" else "") + f"Debug-1.1.{args.from_code - 4}.apk"))
        if args.from_code == 171 and not previous.exists():
            previous = ROOT / "work/release-final-168-qa" / f"{args.edition}-171.apk"
        for path in (previous, runner):
            if b"Success" not in adb("install", "-r", "-t", str(path)):
                raise RuntimeError("Install failed")
        print(args.edition, "prepared")
        return
    if stage in ("upgrade", "offline"):
        if b"Active default network: none" not in adb("shell", "dumpsys", "connectivity"):
            parser.error("Disconnect QA emulator first")
    code = args.from_code if stage in ("login", "save", "baseline", "upgrade") else args.from_code + 1
    if f"versionCode={code} ".encode() not in adb("shell", "dumpsys", "package", pkg):
        parser.error("Unexpected version")
    if stage == "upgrade":
        target = APK / args.edition / "debug" / f"app-{args.edition}-debug.apk"
        if b"Success" not in adb("install", "-r", str(target)):
            raise RuntimeError("Upgrade failed")
        if f"versionCode={args.from_code + 1} ".encode() not in adb("shell", "dumpsys", "package", pkg):
            parser.error("Upgrade target mismatch")
        stage = "offline"
    if stage == "baseline":
        stage = "online"  # Require an unchanged second read before replacing the old APK.
    parts = ["shell", "am", "instrument", "-w", "-e", "class", "ir.metromax.AccountUpgradeTest",
             "-e", "accountStage", stage, pkg + ".test/androidx.test.runner.AndroidJUnitRunner"]
    with subprocess.Popen([*command, *parts], stdout=subprocess.PIPE, stderr=subprocess.DEVNULL) as proc:
        if stage == "login":
            for _ in range(60):
                if proc.poll() is not None:
                    break
                if b"ready" in adb("shell", f"run-as {pkg} sh -c 'test -p files/qa-input' && echo ready || true"):
                    rows = (ROOT / "account_test.txt").read_text(encoding="utf-8-sig").splitlines()
                    who, = [l.split("=", 1)[1].strip() for l in rows if "ملی" in l]
                    secret, = [l.split("=", 1)[1].strip() for l in rows if "رمز" in l]
                    if not who.isdecimal() or len(who) != 10 or not secret:
                        parser.error("Invalid test file")
                    adb("shell", "-T", f"run-as {pkg} sh -c 'test -p files/qa-input && cat > files/qa-input'",
                        payload=f"{who}\n{secret}\n".encode())
                    break
                time.sleep(1)
            else:
                proc.kill()
                raise RuntimeError("No QA input pipe")
        output = proc.communicate(timeout=180)[0]
    if b"OK (1 test)" not in output or b"ignored" in output.lower():
        import re
        print("changed fields", re.findall(rb"Changed fields ([a-z|]+)", output)[:1])
        print("filled fields", re.findall(rb"Filled ([a-z|]+)", output)[:1])
        print("failed at", re.findall(rb"AccountUpgradeTest.kt:(\d+)", output)[:2])
        for cause in (b"OFFLINE", b"UNAVAILABLE", b"WRONG", b"LIMIT", b"SESSION", b"ENDED", b"NoSuchMethodError"):
            if cause in output:
                print(cause.decode())
        raise RuntimeError("Account probe failed")
    print(args.edition, stage, "PASSED")


if __name__ == "__main__":
    main()

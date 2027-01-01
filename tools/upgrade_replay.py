"""Run only on a fresh isolated MetroAudit161 emulator, never on a phone."""
import argparse
import subprocess
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
APK = ROOT / "android/app/build/outputs/apk"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--adb", default="adb")
    parser.add_argument("--from-code", type=int, choices=(164, 165, 166, 167, 168, 169, 170, 171), default=164)
    parser.add_argument("--serial", required=True)
    parser.add_argument("stage", choices=("seed", "upgrade", "verify", "replay", "service", "screens"))
    parser.add_argument("--screens-dir", type=Path, help="Fresh private output folder for emulator screenshots")
    parser.add_argument("--edition", choices=("user", "admin", "both"), default="both")
    args = parser.parse_args()
    if not args.serial.startswith("emulator-"):
        parser.error("Disposable emulator required")

    def adb(*cmd):
        return subprocess.check_output([args.adb, "-s", args.serial, *cmd], text=True,
                                       encoding="utf-8", errors="replace", timeout=150)

    if adb("emu", "avd", "name").splitlines()[0] not in ("MetroAudit161", "MetroAudit161B", "MetroAudit167"):
        parser.error("Unexpected emulator")
    if (adb("shell", "getprop", "sys.boot_completed").strip() != "1"
            or adb("shell", "settings", "get", "global", "airplane_mode_on").strip() != "1"
            or "Active default network: none" not in adb("shell", "dumpsys", "connectivity")):
        parser.error("Boot fully, enable airplane mode and disable Wi-Fi and mobile data on the test emulator")

    for edition in ("user", "admin"):
        if args.edition not in (edition, "both"):
            continue
        pkg = "ir.metromax.admin.debug" if edition == "admin" else "ir.metromax.debug"
        target = APK / edition / "debug" / f"app-{edition}-debug.apk"
        runner = APK / "androidTest" / edition / "debug" / f"app-{edition}-debug-androidTest.apk"
        if args.stage in ("seed", "upgrade"):
            if f"versionCode={args.from_code} " not in adb("shell", "dumpsys", "package", pkg):
                raise RuntimeError(f"Expected archived Debug {args.from_code}")
            apk = runner if args.stage == "seed" else target
            if "Success" not in adb("install", "-r", str(apk)):
                raise RuntimeError("Installation failed")
        if args.stage != "seed" and f"versionCode={args.from_code + 1} " not in adb("shell", "dumpsys", "package", pkg):
            raise RuntimeError(f"Expected build {args.from_code + 1}")
        if args.stage == "screens":
            screens(adb, pkg, edition, args.screens_dir)
            continue
        if args.stage == "service" and edition != "admin":
            parser.error("Use --edition admin for service replay")
        if args.stage in ("replay", "service"):
            for name in ("READ_PHONE_STATE", "POST_NOTIFICATIONS"):
                adb("shell", "pm", "grant", pkg, "android.permission." + name)
            for permission in ("COARSE", "FINE"):
                adb("shell", "pm", "grant", pkg, f"android.permission.ACCESS_{permission}_LOCATION")
        result = adb("shell", "am", "instrument", "-w", "-e", "class", "ir.metromax.UpgradeReplayTest",
                     "-e", "metroStage", args.stage, pkg + ".test/androidx.test.runner.AndroidJUnitRunner")
        if "OK (1 test)" not in result or "ignored" in result.lower():
            print(*[s for s in result.splitlines() if "UpgradeReplayTest.kt:" in s or "Exception:" in s][:3])
            raise RuntimeError(f"{edition} {args.stage} failed")
        print(edition, args.stage, "PASSED", flush=True)


def screens(adb, pkg, edition, output=None):
    """Only capture predefined test compositions on the isolated offline AVD."""
    import base64
    directory = output or ROOT / "work/release-readiness-163-qa/screenshots"
    directory.mkdir(exist_ok=True)
    for page in ("required", "optional", "about"):
        for lang in ("fa", "en"):
            # Dialog windows resolve strings from the Activity context, outside the test composition.
            adb("shell", "cmd", "locale", "set-app-locales", pkg, "--locales", lang)
            result = adb("shell", "am", "instrument", "-w", "-e", "class", "ir.metromax.ui.UpdateUiTest",
                         "-e", "updatePage", page, "-e", "language", lang,
                         pkg + ".test/androidx.test.runner.AndroidJUnitRunner")
            if "OK (1 test)" not in result or "ignored" in result.lower():
                print([line for line in result.splitlines() if "UpdateUiTest.kt:" in line][:3])
                raise RuntimeError(f"{edition} {page} {lang} failed")
            png = base64.b64decode(adb("exec-out", "run-as", pkg, "base64", "files/update-preview.png"))
            if not png.startswith(bytes.fromhex("89504e470d0a1a0a")):
                raise ValueError("Invalid fixture image")
            (directory / f"{edition}-{page}-{lang}.png").write_bytes(png)
            print(edition, page, lang, "PASSED", flush=True)


if __name__ == "__main__":
    main()

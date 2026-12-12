"""Build, optionally test, and install both MetroMax editions using local tools."""

import argparse
import json
import os
from pathlib import Path
import re
import shutil
import subprocess


ROOT = Path(__file__).resolve().parents[1]
ANDROID = ROOT / "android"
EDITIONS = (("user", "ir.metromax.debug", "MetroMax-Debug"), ("admin", "ir.metromax.admin.debug", "MetroMax-Admin-Debug"))


def command(*args, capture=False, cwd=ROOT, env=None):
    """Run one tool and let a failure stop the pipeline."""
    result = subprocess.run(args, cwd=cwd, env=env, check=True, text=True, capture_output=capture)
    return result.stdout if capture else None


def select_device(adb, requested):
    """Use one authorized physical phone by default; an explicit serial can select an emulator."""
    devices = {
        fields[0]: fields[1]
        for line in command(adb, "devices", capture=True).splitlines()[1:]
        if len(fields := line.split()) >= 2
    }
    if requested:
        if devices.get(requested) != "device":
            raise ValueError(f"ADB device {requested} is not online and authorized.")
        return requested
    phones = [serial for serial, state in devices.items() if state == "device" and not serial.startswith("emulator-")]
    if len(phones) != 1:
        raise ValueError("Connect exactly one authorized phone or specify --serial.")
    return phones[0]


def artifacts():
    """Validate both build outputs against the configured version and package before installation."""
    build = (ANDROID / "app/build.gradle.kts").read_text(encoding="utf-8")
    version = re.search(r'versionName\s*=\s*"(1\.1\.\d+)"', build).group(1)
    code = int(re.search(r"versionCode\s*=\s*(\d+)", build).group(1))
    for flavor, package, name in EDITIONS:
        directory = ANDROID / "app/build/outputs/apk" / flavor / "debug"
        metadata = json.loads((directory / "output-metadata.json").read_text(encoding="utf-8"))
        item, = metadata["elements"]
        apk = directory / item["outputFile"]
        if (metadata["applicationId"], item["versionName"], item["versionCode"]) != (package, version, code) or not apk.is_file():
            raise ValueError(f"Missing or mismatched APK for {package}.")
        yield package, apk, ROOT / "dist" / f"{name}-{version}.apk", version, code


def main():
    """Build the locally signed debug packages and verify the phone reports the expected version."""
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", help="Target ADB device serial")
    parser.add_argument("--check", action="store_true", help="Also run Python tests, Android unit tests and Lint")
    parser.add_argument("--build-only", action="store_true", help="Build and archive without using a device")
    args = parser.parse_args()
    try:
        if not args.build_only:
            adb = shutil.which("adb") or "D:/DevTools/Android/Sdk/platform-tools/adb.exe"
            serial = select_device(adb, args.serial)
        env = os.environ.copy()
        env.setdefault("JAVA_HOME", "D:/DevTools/jdk-17")
        tasks = [":app:assembleUserDebug", ":app:assembleAdminDebug"]
        if args.check:
            command(os.sys.executable, "-m", "unittest", "discover", "-s", "tests", cwd=ROOT / "tools")
            tasks = [":app:testUserDebugUnitTest", ":app:testAdminDebugUnitTest",
                     ":app:lintUserDebug", ":app:lintAdminDebug", *tasks]
        command("cmd.exe", "/d", "/c", "gradlew.bat", "--offline", "--max-workers=1", *tasks, cwd=ANDROID, env=env)
        outputs = list(artifacts())
        for _, apk, archive, _, _ in outputs:
            archive.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy2(apk, archive)
            print(archive, flush=True)
        if not args.build_only:
            for package, _, archive, version, code in outputs:
                command(adb, "-s", serial, "install", "-r", str(archive))
                installed = command(adb, "-s", serial, "shell", "dumpsys", "package", package, capture=True)
                if f"versionName={version}" not in installed.split() or f"versionCode={code}" not in installed.split():
                    raise ValueError(f"Installed version could not be verified for {package}.")
                print(f"{package}: {version} ({code}) verified on {serial}", flush=True)
    except (OSError, ValueError, subprocess.CalledProcessError) as error:
        parser.exit(1, f"Build or installation failed: {error}\n")


if __name__ == "__main__":
    main()

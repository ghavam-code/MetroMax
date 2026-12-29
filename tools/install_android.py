"""Build, optionally test, and install both MetroMax editions using local tools."""

import argparse
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile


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


def variants(kind, edition):
    """Keep package IDs and archive names distinct for all four builds."""
    for flavor, package, name in EDITIONS:
        if edition in ("both", flavor):
            if kind == "release":
                package = package.removesuffix(".debug")
                name = name.removesuffix("-Debug")
            yield flavor, package, name


def tasks_for(kind, edition):
    return [f":app:assemble{flavor.title()}{kind.title()}" for flavor, _, _ in variants(kind, edition)]


def certificate(apk, signer, env):
    """Require one verified signer. Android also checks the signature during upgrade."""
    output = command(str(Path(env["JAVA_HOME"]) / "bin/java.exe"), "-jar", str(signer),
                     "verify", "--print-certs", str(apk), capture=True, env=env)
    digest, = re.findall(r"Signer #\d+ certificate SHA-256 digest: ([a-fA-F0-9]{64})", output)
    return digest.upper()


def signed_release(apk, directory, env, adb, serial, package):
    """Verify alignment, sign outside Gradle and compare both certificates to the actual compiled pin."""
    sdk = Path(env.get("ANDROID_HOME") or env.get("ANDROID_SDK_ROOT") or "D:/DevTools/Android/Sdk")
    tools = sdk / "build-tools/36.0.0"
    signer = tools / "lib/apksigner.jar"
    config = ANDROID / "app/build/generated/source/buildConfig" / apk.parent.parent.name / "release/ir/metromax/BuildConfig.java"
    pin, = re.findall(r'SIGNER_SHA256 = "([a-fA-F0-9]{64})"', config.read_text(encoding="utf-8"))
    signed = directory / (package + ".apk")
    command(str(tools / "zipalign.exe"), "-c", "-P", "16", "4", str(apk))
    command("powershell.exe", "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass",
            "-File", str(ROOT / "tools/sign_android.ps1"), str(signer), str(apk), str(signed), env=env)
    if certificate(signed, signer, env) != pin.upper():
        raise ValueError(f"Signing certificate does not match the compiled pin for {package}.")
    if serial:
        device = (adb, "-s", serial)
        packages = command(*device, "shell", "pm", "list", "packages", package, capture=True)
        if f"package:{package}" in packages.splitlines():
            paths = command(*device, "shell", "pm", "path", package, capture=True)
            base, = [line.removeprefix("package:") for line in paths.splitlines() if line.endswith("/base.apk")]
            existing = directory / (package + "-installed.apk")
            command(*device, "pull", base, str(existing))
            if certificate(existing, signer, env) != pin.upper():
                raise ValueError(f"Installed certificate differs for {package}. No uninstall attempted.")
    return signed


def artifacts(kind="debug", edition="both"):
    """Validate both build outputs against the configured version and package before installation."""
    build = (ANDROID / "app/build.gradle.kts").read_text(encoding="utf-8")
    version = re.search(r'versionName\s*=\s*"(1\.1\.\d+)"', build).group(1)
    code = int(re.search(r"versionCode\s*=\s*(\d+)", build).group(1))
    for flavor, package, name in variants(kind, edition):
        directory = ANDROID / "app/build/outputs/apk" / flavor / kind
        metadata = json.loads((directory / "output-metadata.json").read_text(encoding="utf-8"))
        item, = metadata["elements"]
        apk = directory / item["outputFile"]
        if (metadata["applicationId"], item["versionName"], item["versionCode"]) != (package, version, code) or not apk.is_file():
            raise ValueError(f"Missing or mismatched APK for {package}.")
        yield package, apk, ROOT / "dist" / f"{name}-{version}.apk", version, code


def verify_mapping(apk, package):
    """Match the generated mapping ID to the signed APK and archive the map by APK digest."""
    import hashlib
    import xml.etree.ElementTree as ET
    import zipfile
    edition = "admin" if package.endswith(".admin") else "user"
    build = ANDROID / "app/build"
    resource = build / f"generated/res/injectCrashlyticsMappingFileId{edition.title()}Release/values"
    mid = ET.parse(resource / "com_google_firebase_crashlytics_mappingfileid.xml").find("string").text
    with zipfile.ZipFile(apk) as archive:
        table = archive.read("resources.arsc")
    if not mid or not any(mid.encode(enc) in table for enc in ("utf-8", "utf-16le")):
        raise ValueError("APK mapping ID mismatch")
    digest = hashlib.sha256(apk.read_bytes()).hexdigest()
    folder = ROOT / "work/release-readiness-163-qa" / "private-mappings" / digest
    folder.mkdir(parents=True, exist_ok=True)
    shutil.copy2(build / f"outputs/mapping/{edition}Release/mapping.txt", folder)
    (folder / "id.txt").write_text(mid, encoding="ascii")


def main():
    """Build selected APKs and verify the phone reports the expected versions."""
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--upload-mapping", type=int, metavar="AUTHORIZED_VERSION_CODE",
                        help="Build and upload authorized Firebase release mappings together")
    parser.add_argument("--release", action="store_true", help="Sign release packages with the local Windows key")
    parser.add_argument("--edition", choices=("both", "user", "admin"), default="both")
    parser.add_argument("--serial", help="Target ADB device serial")
    parser.add_argument("--check", action="store_true", help="Also run Python tests, Android unit tests and Lint")
    parser.add_argument("--build-only", action="store_true", help="Build and archive without using a device")
    args = parser.parse_args()
    kind = "release" if args.release else "debug"
    adb = serial = None
    try:
        if not args.build_only:
            adb = shutil.which("adb") or "D:/DevTools/Android/Sdk/platform-tools/adb.exe"
            serial = select_device(adb, args.serial)
        env = os.environ.copy()
        env.setdefault("JAVA_HOME", "D:/DevTools/jdk-17")
        if args.upload_mapping is not None:
            build = (ANDROID / "app/build.gradle.kts").read_text(encoding="utf-8")
            if not args.release or not args.build_only or not re.search(rf"versionCode\s*=\s*{args.upload_mapping}\b", build):
                raise ValueError("Mapping upload requires release build-only and the current versionCode")
        tasks = tasks_for(kind, args.edition)
        if args.upload_mapping is not None:
            tasks = [f"-PmetroUploadMapping={args.upload_mapping}", "-PmetroFirebase=enabled", *tasks]
        if args.check:
            command(os.sys.executable, "-m", "unittest", "discover", "-s", "tests", cwd=ROOT / "tools")
            tasks = [":app:testUserDebugUnitTest", ":app:testAdminDebugUnitTest",
                     ":app:lintUserDebug", ":app:lintAdminDebug", *tasks]
        command("cmd.exe", "/d", "/c", "gradlew.bat", "--offline", "--max-workers=1", *tasks, cwd=ANDROID, env=env)
        outputs = list(artifacts(kind, args.edition))
        with tempfile.TemporaryDirectory(prefix="metromax-apk-") as work:
            prepared = []
            for package, apk, archive, _, _ in outputs:
                if args.release:
                    apk = signed_release(apk, Path(work), env, adb, serial, package)
                if args.upload_mapping is not None:
                    verify_mapping(apk, package)
                prepared.append((apk, archive))
            for apk, archive in prepared:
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
                if not args.release:
                    # Avoid first-use compilation stalls on development phones that support ART.
                    try:
                        result = subprocess.run(
                            [adb, "-s", serial, "shell", "cmd", "package", "compile", "-m", "speed", "-f", package],
                            capture_output=True, text=True, timeout=90,
                        )
                        if result.returncode or "Success" not in result.stdout.split():
                            print(f"{package}: ART precompilation unavailable. Installation verified.")
                        else:
                            print(f"{package}: ART precompiled.")
                    except (OSError, subprocess.TimeoutExpired) as error:
                        print(f"{package}: ART precompilation skipped ({type(error).__name__}).")
    except (OSError, ValueError, KeyError, subprocess.CalledProcessError) as error:
        parser.exit(1, f"Build or installation failed: {error}\n")


if __name__ == "__main__":
    main()

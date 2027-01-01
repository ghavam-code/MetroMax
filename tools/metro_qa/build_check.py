"""Cross-check local artifacts, permissions, raw reference files and matching R8 classes. No installation."""
import argparse
import hashlib
import os
from pathlib import Path
import subprocess
import sys

TOOLS = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(TOOLS))
import apk_size
import check_release_assets
import install_android


def verify(package, path, version, code, release):
    sdk = Path(os.environ.get("ANDROID_HOME") or os.environ["ANDROID_SDK_ROOT"])
    aapt = sdk / "build-tools/36.0.0" / ("aapt.exe" if os.name == "nt" else "aapt")
    info = subprocess.check_output([aapt, "dump", "badging", path]).decode("utf8", "replace")
    if f"name='{package}' versionCode='{code}' versionName='{version}'" not in info:
        raise ValueError("APK identity mismatch")
    if ("android.permission.REQUEST_INSTALL_PACKAGES" in info) != release:
        raise ValueError("Wrong installer permission")
    if "android.permission.FOREGROUND_SERVICE_LOCATION" not in info or "android.permission.ACCESS_BACKGROUND_LOCATION" in info:
        raise ValueError("Unexpected tracking permissions")
    if release:
        check_release_assets.check(path)
        mapping = TOOLS.parent / "android/app/build/outputs/mapping/userRelease/mapping.txt"
        if any(apk_size.public_audit(path, mapping).values()):
            raise ValueError("Unexpected reference or Admin component")
        needed = {"JournalDatabase_Impl", "ReferenceDatabase_Impl"}
        with mapping.open(encoding="utf8") as lines:
            for line in lines:
                if not line.startswith(" ") and " -> " in line:
                    needed.discard(line.split(" -> ")[0].split(".")[-1])
        if needed:
            raise ValueError("Missing Room classes")
    with path.open("rb") as stream:
        print(package, version, code, path.stat().st_size, hashlib.file_digest(stream, "sha256").hexdigest())


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--signed", type=Path, help="Check separate official signed User copy against production pin")
    args = parser.parse_args()
    for kind, editions in [("debug", "both"), ("release", "user")]:
        for pkg, apk, _, version, code in install_android.artifacts(kind, editions):
            verify(pkg, apk, version, code, kind == "release")
            if args.signed and kind == "release":
                sys.path.insert(0, str(TOOLS.parent / "website/tools"))
                from prepare_download import identity
                if identity(args.signed) != (int(code), version):
                    raise ValueError("Unexpected signed release")
                verify(pkg, args.signed, version, code, True)


if __name__ == "__main__":
    main()

"""Verify an official APK in a temporary local site, with no writes to the publication tree."""
import argparse
import hashlib
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[2]


def preview(apk, expected):
    """Run the same website and database dry runs against one hash-named copy."""
    tools = ROOT / "website/tools"
    sys.path.insert(0, str(tools))
    import prepare_download
    _, version = prepare_download.identity(apk)
    with apk.open("rb") as stream:
        digest = hashlib.file_digest(stream, "sha256").hexdigest()
    with tempfile.TemporaryDirectory() as work:
        site = Path(work) / "website"
        (site / "tools").mkdir(parents=True)
        (site / "site/download").mkdir(parents=True)
        for script in ("prepare_download.py", "update_manifest.py"):
            shutil.copyfile(tools / script, site / "tools" / script)
        target = site / "site/download" / f"MetroMax-{version}-{digest[:16]}.apk"
        shutil.copyfile(apk, target)
        subprocess.run([sys.executable, "website/tools/update_manifest.py", "--dry-run"], cwd=work, check=True)
        subprocess.run([sys.executable, ROOT / "tools/publish/update_release.py", "--dry-run",
                        "--apk", target, "--expected", expected], check=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path)
    parser.add_argument("--expected", required=True)
    args = parser.parse_args()
    preview(args.apk, args.expected)

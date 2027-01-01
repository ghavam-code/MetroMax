"""Public User release metadata. Default is local inspection, no credentials required."""
import argparse
import hashlib
import json
import re
from pathlib import Path
import tempfile
import urllib.request

import prepare_download as release

ORIGIN = "https://metromaxiran.ir/"
KEY = "last_Version_avaible_for_updateing"


def metadata(file):
    code, name = release.identity(file)
    if not re.fullmatch(r"[0-9]{1,3}\.[0-9]{1,3}\.[0-9]{1,3}", name) or code <= 0:
        raise ValueError("Unsupported Android version")
    with file.open("rb") as stream:
        sha = hashlib.file_digest(stream, "sha256").hexdigest()
    filename = f"MetroMax-{name}-{sha[:16]}.apk"
    if file.name != filename or not release.GENERATED.fullmatch(filename) or file.is_symlink():
        raise ValueError("Unexpected APK name")
    size = file.stat().st_size
    if not 0 < size <= 200 * 1024**2:
        raise ValueError("APK size outside supported range")
    return dict(package_name="ir.metromax", version_name=name, version_code=code,
                url=ORIGIN + "download/" + filename, sha256=sha, size_bytes=size)


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *args):
        return None


def verify_public(info, manifest=True):
    opener = urllib.request.build_opener(NoRedirect)
    with opener.open(info["url"], timeout=30) as response:
        digest = hashlib.sha256()
        size = 0
        while chunk := response.read(1024 * 1024):
            size += len(chunk)
            if size > info["size_bytes"]:
                raise ValueError("Unexpected remote length")
            digest.update(chunk)
        if response.status != 200 or size != info["size_bytes"] or digest.hexdigest() != info["sha256"]:
            raise ValueError("Remote APK mismatch")
    if manifest:
        with opener.open(ORIGIN + "update.json", timeout=15) as response:
            body = response.read(4001)
            if response.status != 200 or len(body) > 4000 or json.loads(body) != info:
                raise ValueError("Remote update.json mismatch")


def publish_manifest(client, bucket, apk, info):
    import publish_arvan as publisher
    publisher.verify_existing(client, bucket, "download/" + apk.name, apk)
    verify_public(info, manifest=False)
    with tempfile.TemporaryDirectory() as tmp:
        path = Path(tmp) / "update.json"
        path.write_text(json.dumps(info, sort_keys=True), encoding="utf8")
        publisher.upload(client, bucket, path, path.name)
        publisher.verify_existing(client, bucket, path.name, path)
    verify_public(info)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    modes = parser.add_mutually_exclusive_group()
    modes.add_argument("--dry-run", action="store_true")
    modes.add_argument("--verify", action="store_true")
    modes.add_argument("--publish", action="store_true")
    args = parser.parse_args()
    paths = list((release.ROOT / "site/download").glob("*.apk"))
    if len(paths) != 1:
        parser.error("Stage one signed User APK with prepare_download.py first")
    info = metadata(paths[0])
    if args.publish:
        import publish_arvan
        publish_arvan.main(with_manifest=True)
    elif args.verify:
        verify_public(info)
    print(json.dumps(info, indent=2))
    if args.verify or args.publish:
        print("Verified. Separate database approval required for", KEY, info["version_name"])


if __name__ == "__main__":
    main()

#!/usr/bin/env python3
"""Upload website/site to Arvan Object Storage (S3) with public-read ACL.

Reads credentials from arvan_s3.txt at the repo root (git-ignored).
Does not upload APKs; empty download/ stays as «به‌زودی».
"""
from __future__ import annotations

import mimetypes
import sys
from pathlib import Path

try:
    import boto3
    from botocore.client import Config
except ImportError:
    print("pip install boto3 first", file=sys.stderr)
    sys.exit(1)

ROOT = Path(__file__).resolve().parents[2]
CREDS = ROOT / "arvan_s3.txt"
SITE = ROOT / "website" / "site"
SKIP_NAMES = {".gitkeep", "Thumbs.db", ".DS_Store"}


def load_creds() -> dict[str, str]:
    if not CREDS.is_file():
        raise SystemExit(f"missing {CREDS.name}; paste Secret Key there")
    out: dict[str, str] = {}
    for raw in CREDS.read_text(encoding="utf-8").splitlines():
        line = raw.strip()
        if not line or line.startswith("#") or "=" not in line:
            continue
        k, v = line.split("=", 1)
        out[k.strip()] = v.strip()
    need = ("endpoint", "region", "bucket", "access_key", "secret_key")
    for k in need:
        if not out.get(k) or out[k].startswith("PASTE"):
            raise SystemExit(f"{CREDS.name}: set {k}")
    return out


def content_type(path: Path) -> str:
    if path.suffix.lower() == ".html":
        return "text/html; charset=utf-8"
    if path.suffix.lower() == ".js":
        return "text/javascript; charset=utf-8"
    if path.suffix.lower() == ".css":
        return "text/css; charset=utf-8"
    if path.suffix.lower() == ".ttf":
        return "font/ttf"
    if path.suffix.lower() == ".webp":
        return "image/webp"
    if path.suffix.lower() == ".svg":
        return "image/svg+xml"
    guessed, _ = mimetypes.guess_type(str(path))
    return guessed or "application/octet-stream"


def cache_control(path: Path) -> str:
    if path.suffix.lower() in {".html", ".txt"}:
        return "public, max-age=60, must-revalidate"
    return "public, max-age=31536000, immutable"


def main() -> None:
    c = load_creds()
    if not SITE.is_dir():
        raise SystemExit(f"missing {SITE}")
    client = boto3.client(
        "s3",
        endpoint_url=c["endpoint"],
        aws_access_key_id=c["access_key"],
        aws_secret_access_key=c["secret_key"],
        region_name=c["region"],
        config=Config(signature_version="s3v4"),
    )
    bucket = c["bucket"]
    uploaded = 0
    for path in sorted(SITE.rglob("*")):
        if not path.is_file() or path.name in SKIP_NAMES:
            continue
        # No APK / zip on this publish pass.
        if path.suffix.lower() in {".apk", ".zip"}:
            print(f"skip binary {path.relative_to(SITE)}")
            continue
        key = path.relative_to(SITE).as_posix()
        extra = {
            "ACL": "public-read",
            "ContentType": content_type(path),
            "CacheControl": cache_control(path),
        }
        print(f"put {key} ({path.stat().st_size} B)")
        client.upload_file(str(path), bucket, key, ExtraArgs=extra)
        uploaded += 1
    # Drop the old maintenance landing page so the error doc cannot serve it.
    try:
        client.delete_object(Bucket=bucket, Key="maintenance.html")
        print("deleted maintenance.html")
    except Exception as exc:  # noqa: BLE001 — best-effort cleanup
        print(f"maintenance.html delete skipped: {exc}")
    print(f"done: {uploaded} objects → s3://{bucket}/")


if __name__ == "__main__":
    main()

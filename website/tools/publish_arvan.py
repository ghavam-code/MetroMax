#!/usr/bin/env python3
"""Upload website/site to Arvan Object Storage (S3) with public-read ACL.

Reads credentials from arvan_s3.txt at the repo root (git-ignored).
Verify downloads before publishing the entry page.
"""
from __future__ import annotations

import filecmp
import mimetypes
from pathlib import Path
import tempfile
from html.parser import HTMLParser
from urllib.parse import urlsplit

import prepare_download as release

ROOT = Path(__file__).resolve().parents[2]
CREDS = ROOT / "arvan_s3.txt"
SITE = ROOT / "website" / "site"
PUBLIC_FILES = Path(__file__).with_name("public_files.txt").read_text(encoding="utf8").splitlines()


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
    if path.suffix.lower() == ".webmanifest":
        return "application/manifest+json"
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
    if path.suffix == ".apk":
        return "application/vnd.android.package-archive"
    if path.suffix == ".zip":
        return "application/zip"
    guessed, _ = mimetypes.guess_type(str(path))
    return guessed or "application/octet-stream"


def cache_control(path: Path) -> str:
    if path.suffix.lower() in {".html", ".txt", ".xml", ".css", ".js", ".webmanifest", ".json", ".svg"}:
        return "public, max-age=60, must-revalidate"
    return "public, max-age=31536000, immutable"


class DownloadLinks(HTMLParser):
    """Find even malformed download links before allowing the HTML to go live."""
    def __init__(self, html):
        super().__init__()
        self.links = []
        self.feed(html)

    def handle_starttag(self, tag, attrs):
        values = dict(attrs)
        href = values.get("href") or ""
        if tag == "a" and ("download" in values or "download/" in href or
                           urlsplit(href).path.lower().endswith((".apk", ".zip"))):
            self.links.append(href)


def public_path(site, key):
    """Reject missing files and links through any parent directory."""
    if not key or any(part in ("", ".", "..") or part.startswith(".") for part in key.split("/")):
        raise ValueError("مسیر عمومی نامعتبر است.")
    if "\\" in key or ":" in key:
        raise ValueError("مسیر عمومی نامعتبر است.")
    path = site
    for part in key.split("/"):
        path = path / part
        if path.is_symlink() or path.is_junction():
            raise ValueError("انتشار میان‌بر مجاز نیست.")
    if not path.is_file() or not path.stat().st_size:
        raise ValueError(f"فایل عمومی پیدا نشد یا خالی است. {key}")
    return path


def upload(client, bucket, path, key, **headers):
    client.upload_file(str(path), bucket, key, ExtraArgs={
        "ACL": "public-read", "ContentType": content_type(path),
        "CacheControl": cache_control(path), **headers,
    })


def verify_existing(client, bucket, key, local):
    """For a page-only update, compare the existing public object without overwriting it."""
    remote = client.get_object(Bucket=bucket, Key=key)["Body"]
    try:
        with local.open("rb") as stream:
            for chunk in iter(lambda: stream.read(1024 * 1024), b""):
                if remote.read(len(chunk)) != chunk:
                    raise ValueError("محتوای بسته با نسخهٔ منتشرشده متفاوت است.")
            if remote.read(1):
                raise ValueError("طول بسته با نسخهٔ منتشرشده متفاوت است.")
    finally:
        remote.close()


def publish(client, bucket, site=SITE, include=(), reuse=False, manifest=None):
    """Stage only reviewed assets and verify the referenced binary before any HTML."""
    if site.is_symlink() or site.is_junction():
        raise ValueError("پوشهٔ سایت نباید میان‌بر باشد.")
    files = {key: public_path(site, key) for key in PUBLIC_FILES}
    links = {}
    for key, path in files.items():
        if path.suffix.lower() in {".apk", ".zip"} or key.startswith("download/"):
            raise ValueError("فایل نصب نباید در فهرست ثابت باشد.")
        if path.suffix == ".html":
            found = DownloadLinks(path.read_text(encoding="utf8")).links
            if found and key not in release.HOME_PAGES:
                raise ValueError("لینک مستقیم فقط در صفحهٔ اصلی مجاز است.")
            if found:
                links[key] = found
    if manifest and not links:
        raise ValueError("No direct APK link for update")
    if links:
        name = next(iter(links.values()))[0].removeprefix("/download/")
        key = "download/" + name
        if links != {page: ["/" + key] for page in release.HOME_PAGES} or not release.GENERATED.fullmatch(name):
            raise ValueError("لینک دانلود غیرمجاز است.")
        path = public_path(site, key)
        # Rebuild from the approved input to recheck every APK, including ZIP members.
        with tempfile.TemporaryDirectory() as tmp:
            verified, detail = release.bundle(site.parent / "download", Path(tmp), include)
            homes = [files[page].read_text(encoding="utf8") for page in release.HOME_PAGES]
            if (not verified or verified.name != name or not filecmp.cmp(verified, path, shallow=False)
                    or any(release.render(html, name, detail) != html for html in homes)):
                raise ValueError("بسته و اطلاعات دانلود با ورودی تأییدشده یکسان نیستند.")
            if manifest and (not key.endswith(".apk") or manifest["url"] != "https://metromaxiran.ir/" + key):
                raise ValueError("Update manifest does not describe this download")
            if reuse:
                verify_existing(client, bucket, key, verified)
            else:
                upload(client, bucket, verified, key, ContentDisposition="attachment")
            try:
                result = client.head_object(Bucket=bucket, Key=key)
            except Exception as error:
                raise RuntimeError("فایل دانلود در مقصد تأیید نشد. انتشار صفحه متوقف شد.") from error
            if result.get("ContentLength") != verified.stat().st_size:
                raise RuntimeError("حجم فایل مقصد نادرست است. انتشار صفحه متوقف شد.")
            if manifest:
                import update_manifest
                update_manifest.publish_manifest(client, bucket, verified, manifest)
    for key, path in files.items():
        upload(client, bucket, path, key)


def main(with_manifest=False) -> None:
    import boto3
    from botocore.client import Config

    include = release.attachments()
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
    # Check before any upload, and advance the release record only after publishing succeeds.
    ledger = SITE.parent / "RELEASE_FLOOR"
    code, name = ledger.read_text(encoding="ascii").strip().split()
    apks = [p for p in release.collect(SITE.parent / "download") if p.suffix.lower() == ".apk"]
    if len(apks) > 1:
        raise ValueError("فقط یک نسخهٔ مسافر برای انتشار مجاز است.")
    linked = any(DownloadLinks((SITE / page).read_text(encoding="utf8")).links for page in release.HOME_PAGES)
    if linked != bool(apks):
        raise ValueError("ابتدا بستهٔ دانلود و لینک‌های آن را هماهنگ کنید.")
    reuse = False
    if apks:
        candidate = release.identity(apks[0])
        previous = int(code), name
        reuse = previous == candidate
        if not reuse:
            release.validate_successor(previous, candidate)
    if with_manifest:
        import update_manifest
        staged, = (SITE / "download").glob("*.apk")
        manifest = update_manifest.metadata(staged)
        if not apks or not filecmp.cmp(staged, apks[0], shallow=False):
            raise ValueError("Staged APK differs from signed release")
    publish(client, c["bucket"], include=include, reuse=reuse, manifest=manifest if with_manifest else None)
    if apks and not reuse:
        temporary = ledger.with_suffix(".tmp")
        temporary.write_text(f"{candidate[0]} {candidate[1]}\n", encoding="ascii")
        temporary.replace(ledger)


if __name__ == "__main__":
    main()

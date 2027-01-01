"""Prepare direct, versioned download links for the static MetroMax website."""
import argparse
import hashlib
import os
import re
import shutil
import subprocess
import tempfile
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PIN = "5D8064E58D27C3BE816051EF664C526863BC780B826A2C18BD2A20191C9CE69B"
GENERATED = re.compile(r"MetroMax-[0-9.]+-[0-9a-f]{16}\.(apk|zip)")
ICON = ('<svg viewBox="0 0 24 24" aria-hidden="true" width="21" height="21" fill="none" '
        'stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">'
        '<path d="M12 3v12m-5-5 5 5 5-5M4 16v4h16v-4"/></svg>')


def identity(apk):
    """Verify the Android manifest and production signing key even for renamed APKs."""
    sdk = Path(os.getenv("ANDROID_HOME") or os.getenv("ANDROID_SDK_ROOT") or "D:/DevTools/Android/Sdk")
    tools = sdk / "build-tools/36.0.0"
    java = Path(os.getenv("JAVA_HOME") or "D:/DevTools/jdk-17") / ("bin/java.exe" if os.name == "nt" else "bin/java")
    info = subprocess.check_output([tools / ("aapt.exe" if os.name == "nt" else "aapt"), "dump", "badging", apk]).decode("utf8", "replace")
    match = re.match(r"package: name='ir\.metromax' versionCode='(\d+)' versionName='([0-9]+(?:\.[0-9]+)*)'", info)
    if not match or "application-debuggable" in info:
        raise ValueError(f"فقط نسخهٔ انتشار کاربر مجاز است. {apk.name}")
    cert = subprocess.check_output([java, "-jar", tools / "lib/apksigner.jar",
                                    "verify", "--print-certs", apk]).decode("utf8", "replace")
    if re.findall(r"Signer #\d+ certificate SHA-256 digest: ([0-9A-F]+)", cert.upper(), re.I) != [PIN]:
        raise ValueError(f"امضای نسخهٔ کاربر تأیید نشد. {apk.name}")
    return int(match[1]), match[2]


def version(apk):
    return identity(apk)[1]


def validate_successor(previous, candidate):
    """The publishing gate is independent of test builds and database package versions."""
    old_code, old_name = previous
    code, name = candidate
    if code <= old_code or tuple(map(int, name.split("."))) <= tuple(map(int, old_name.split("."))):
        raise ValueError("شمارهٔ ساخت و نسخهٔ عمومی باید از آخرین انتشار بیشتر باشند.")



def collect(folder):
    """Fail closed on links, hidden files and unexpected content in the public package."""
    files = []
    if folder.is_symlink() or folder.is_junction():
        raise ValueError("پوشهٔ ورودی نباید میان‌بر باشد.")
    for path in sorted(folder.rglob("*")):
        if path.is_symlink() or path.is_junction() or path.name.startswith(".") and path != folder / ".gitkeep":
            raise ValueError(f"فایل مخفی یا پیوند مجاز نیست. {path.name}")
        if path == folder / ".gitkeep" or path.is_dir():
            continue
        if not path.is_file() or path.suffix.lower() not in {".apk", ".pdf", ".txt", ".png", ".jpg", ".webp"}:
            raise ValueError(f"نوع فایل برای انتشار مجاز نیست. {path.name}")
        if path.suffix.lower() != ".apk" and zipfile.is_zipfile(path):
            raise ValueError(f"آرشیو تغییرنام‌یافته مجاز نیست. {path.name}")
        files.append(path)
    return files


def bundle(folder, output, include=()):
    """Keep APK downloads directly installable and preserve paths in multi-file archives."""
    files = collect(folder)
    attachments = {f.relative_to(folder).as_posix() for f in files if f.suffix.lower() != ".apk"}
    if attachments != set(include):
        raise ValueError("فهرست پیوست‌ها با مجوز --include همخوانی ندارد.")
    if not files:
        return None, ""
    versions = [version(f) for f in files if f.suffix.lower() == ".apk"]
    if not versions:
        raise ValueError("حداقل یک فایل APK کاربر لازم است.")
    latest = max(versions, key=lambda v: tuple(map(int, v.split("."))))
    if len(files) == 1:
        artifact = output / "app.apk"
        shutil.copyfile(files[0], artifact)
    else:
        artifact = output / "app.zip"
        with zipfile.ZipFile(artifact, "w") as archive:
            for path in files:
                archive.write(path, path.relative_to(folder).as_posix())
    with artifact.open("rb") as stream:
        digest = hashlib.file_digest(stream, "sha256").hexdigest()[:16]
    name = f"MetroMax-{latest}-{digest}{artifact.suffix}"
    size = artifact.stat().st_size / 1_000_000
    return artifact.rename(output / name), (latest, size, len(versions) > 1)


HOME_PAGES = ("index.html", "en/index.html")


def release_info(name, detail, english):
    if not name:
        return "The Android download will be available soon." if english else "دانلود نسخهٔ اندروید به‌زودی فعال می‌شود."
    latest, size, multiple = detail
    label = "جدیدترین نسخه" if multiple else "نسخهٔ"
    if english:
        label = "Latest version" if multiple else "Version"
    unit = "MB" if english else "مگابایت"
    kind = Path(name).suffix[1:].upper()
    text = f'{label} <bdi>{latest}</bdi> · {size:.1f} {unit} · {kind}'
    if kind == "ZIP":
        text += " · Extract the ZIP and install the APK." if english else " · پس از دانلود، فایل ZIP را باز کنید و APK را نصب کنید."
    return text


def render(html, name, detail):
    """Keep real links in the HTML so downloads work without scripts or bucket listing."""
    english = 'lang="en"' in html.partition("<html")[2].split(">", 1)[0]
    for slot, classes, title in (("nav", "primary cta", "دانلود اپ"),
                                 ("hero", "primary", "دانلود اپلیکیشن"),
                                 ("footer", "primary", "دانلود برای اندروید")):
        if english:
            title = "Get app" if slot == "nav" else "Download for Android"
        if name and slot != "hero":
            body = f'<a class="btn {classes}" href="#get" data-download>{title}</a>'
        elif slot == "nav":
            body = f'<a class="btn {classes}" href="#get">{title}</a>'
        elif name:
            icon = ICON
            body = f'<a class="btn {classes}" href="/download/{name}" download>{icon}{title}</a>'
        else:
            soon = "Coming soon" if english else "به‌زودی"
            body = f'<span class="btn {classes}" aria-disabled="true">{soon}</span>'
        html = replace_slot(html, slot, body)
    return replace_slot(html, "info", release_info(name, detail, english))


def replace_slot(html, slot, body):
    """Reject template drift before replacing any published files."""
    start, end = f"<!-- download:{slot} -->", "<!-- /download -->"
    if html.count(start) != 1 or end not in html.split(start)[1]:
        raise ValueError(f"نشانهٔ دانلود پیدا نشد یا تکراری است. {slot}")
    before, after = html.split(start)
    return before + start + body + end + after.split(end, 1)[1]


def prepare(root, include=()):
    """Stage downloads before publishing the home page. Only remove our own previous outputs."""
    folder, site = root / "download", root / "site"
    folder.mkdir(exist_ok=True)
    public = site / "download"
    public.mkdir(exist_ok=True)
    if public.is_symlink() or public.is_junction():
        raise ValueError("پوشهٔ خروجی نباید میان‌بر باشد.")
    old = list(public.iterdir())
    if any(not p.is_file() or not GENERATED.fullmatch(p.name) for p in old):
        raise ValueError("فایل‌های ورودی را در website/download قرار دهید و خروجی را بررسی کنید.")
    with tempfile.TemporaryDirectory(dir=root) as tmp:
        stage = Path(tmp)
        artifact, detail = bundle(folder, stage, include)
        name = artifact.name if artifact else None
        pages = {site / key: stage / key for key in HOME_PAGES}
        for page in pages:
            html = render(page.read_text(encoding="utf8"), name, detail)
            pages[page].parent.mkdir(exist_ok=True)
            pages[page].write_text(html, encoding="utf8", newline="\n")
        if artifact:
            artifact.replace(public / name)
        for page in pages:
            pages[page].replace(page)
        for path in old:
            if path.name != name:
                path.unlink()
    return name


def attachments():
    """Require a reviewed path for each companion file, both at build and upload."""
    parser = argparse.ArgumentParser()
    parser.add_argument("--include", action="append", default=[], help="مسیر نسبی پیوست عمومی")
    return parser.parse_args().include


if __name__ == "__main__":
    try:
        print(prepare(ROOT, attachments()) or "پوشه خالی است. وضعیت به‌زودی فعال شد.")
    except (OSError, ValueError, subprocess.CalledProcessError) as error:
        raise SystemExit(f"آماده‌سازی انجام نشد. {error}") from None

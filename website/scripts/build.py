"""Stamp one asset version onto the static site and generate the offline worker."""
import argparse
import hashlib
import json
from pathlib import Path
import re
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[1]
SITE = ROOT / "site"
VERSION_FILE = ROOT / "ASSET_VERSION"
VERSION_RE = re.compile(r"[0-9]{8}-[0-9]+")
ASSET_EXT = (".css", ".js", ".png", ".jpg", ".jpeg", ".webp", ".svg", ".woff2", ".ttf", ".webmanifest", ".json")
BOOT_START = "<!-- asset-boot -->"
BOOT_END = "<!-- /asset-boot -->"
HTML_REF = re.compile(r"""(?P<attr>\b(?:href|src)=)(?P<q>["'])(?P<url>[^"']+)(?P=q)""")
CSS_URL = re.compile(r"""url\((?P<q>["']?)(?P<url>(?!data:)[^"')]+)(?P=q)\)""")


def asset_version():
    """Read the publish stamp. Bump it whenever the live site must look new immediately."""
    version = VERSION_FILE.read_text(encoding="utf8").strip()
    if not VERSION_RE.fullmatch(version):
        raise ValueError("ASSET_VERSION must look like 20261221-1")
    return version


def with_version(url, version):
    """Keep the path and replace any previous cache stamp."""
    if url.startswith(("http://", "https://", "mailto:", "data:", "#")):
        return url
    path, _, query = url.partition("?")
    if not path.lower().endswith(ASSET_EXT):
        return url
    kept = [part for part in query.split("&") if part and not part.startswith("v=")]
    kept.append("v=" + version)
    return path + "?" + "&".join(kept)


def stamp_html(text, version):
    """Point every local stylesheet, script, font and image at the current publish stamp."""
    def replace(match):
        return match.group("attr") + match.group("q") + with_version(match.group("url"), version) + match.group("q")
    return HTML_REF.sub(replace, text)


def stamp_css(text, version):
    """Give CSS background images and fonts the same stamp, including unquoted url() values."""
    def replace(match):
        quote = match.group("q")
        return "url(" + quote + with_version(match.group("url"), version) + quote + ")"
    return CSS_URL.sub(replace, text)


def boot_script(version):
    """Run inside the new HTML so an old service worker cannot keep serving yesterday's files."""
    return (
        BOOT_START + "\n<script>\n"
        "(function () {\n"
        "  var version = \"" + version + "\";\n"
        "  window.METROMAX_ASSET_VERSION = version;\n"
        "  if (!(\"serviceWorker\" in navigator) || !window.isSecureContext) return;\n"
        "  var worker = navigator.serviceWorker.controller;\n"
        "  var stale = worker && worker.scriptURL.indexOf(\"v=\" + version) === -1;\n"
        "  function register() {\n"
        "    navigator.serviceWorker.register(\"/sw.js?v=\" + version, {updateViaCache: \"none\"})\n"
        "      .catch(function () { console.warn(\"MetroMax offline registration failed\"); });\n"
        "  }\n"
        "  if (!stale) { register(); return; }\n"
        "  var flag = \"metromax-asset-reload\";\n"
        "  try {\n"
        "    if (sessionStorage.getItem(flag) === version) { register(); return; }\n"
        "    sessionStorage.setItem(flag, version);\n"
        "  } catch (error) { console.warn(\"MetroMax asset reload flag:\", error); }\n"
        "  Promise.all([\n"
        "    navigator.serviceWorker.getRegistrations().then(function (regs) {\n"
        "      return Promise.all(regs.map(function (reg) { return reg.unregister(); }));\n"
        "    }),\n"
        "    caches.keys().then(function (keys) {\n"
        "      return Promise.all(keys.filter(function (key) {\n"
        "        return key.indexOf(\"metromax-site-\") === 0;\n"
        "      }).map(function (key) { return caches.delete(key); }));\n"
        "    })\n"
        "  ]).then(function () { location.reload(); }).catch(function () { register(); });\n"
        "})();\n"
        "</script>\n" + BOOT_END
    )


def stamp_page(text, version):
    """Refresh asset links and the inline boot that retires a previous offline cache."""
    text = stamp_html(text, version)
    boot = boot_script(version)
    if BOOT_START in text and BOOT_END in text:
        before, rest = text.split(BOOT_START, 1)
        _, after = rest.split(BOOT_END, 1)
        return before + boot + after
    marker = "<meta charset=\"utf-8\">"
    if marker not in text:
        marker = "<meta charset=\"utf-8\"/>"
    if text.count(marker) != 1:
        raise ValueError("charset marker missing")
    return text.replace(marker, marker + "\n" + boot, 1)


def stamp_site(version):
    """Rewrite the maintained pages and styles so one version number covers the publish."""
    for path in sorted(SITE.rglob("*.html")):
        path.write_text(stamp_page(path.read_text(encoding="utf8"), version), encoding="utf8", newline="\n")
    for path in sorted((SITE / "assets" / "css").glob("*.css")):
        path.write_text(stamp_css(path.read_text(encoding="utf8"), version), encoding="utf8", newline="\n")


def build():
    version = asset_version()
    stamp_site(version)
    files = (ROOT / "tools/public_files.txt").read_text("utf8").splitlines()
    template = (ROOT / "scripts/worker.js").read_text("utf8")
    digest = hashlib.sha256(template.encode())
    digest.update(version.encode())
    paths = []
    for key in sorted(files):
        if key == "sw.js":
            continue
        if key.startswith("download/") or key.endswith((".apk", ".zip")):
            raise ValueError("Downloads must stay outside the offline cache")
        content = (SITE / key).read_bytes()
        if key.endswith((".html", ".js", ".css", ".json", ".woff2", ".webmanifest", ".svg", ".png")):
            paths.append("/" + key)
            digest.update(key.encode())
            digest.update(hashlib.sha256(content).digest())
    worker = (template.replace("__VERSION__", digest.hexdigest()[:20])
              .replace("__ASSET_VERSION__", version)
              .replace("__FILES__", json.dumps(paths, indent=2)))
    (SITE / "sw.js").write_text(worker, encoding="utf8", newline="\n")


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--check", action="store_true")
    args = parser.parse_args()
    build()
    for test in ["check_seo", "check_networks"] + (["test_routes"] if args.check else []):
        subprocess.run([sys.executable, str(ROOT / "scripts" / (test + ".py"))], check=True)
    print("Offline worker built")

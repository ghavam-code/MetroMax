"""Exercise static downloads without modifying the owner's release directory."""
import functools
import http.server
import io
import re
import tempfile
import threading
import unittest
import urllib.request
import zipfile
from pathlib import Path
from unittest.mock import patch

import prepare_download as release


class VersionTest(unittest.TestCase):
    def test_existing_download_must_match_byte_for_byte(self):
        import publish_arvan
        from unittest.mock import Mock
        client = Mock()
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / "app.apk"
            path.write_bytes(b"same")
            for other in (b"diff", b"same!", b"sam"):
                client.get_object.return_value = {"Body": io.BytesIO(other)}
                with self.assertRaises(ValueError):
                    publish_arvan.verify_existing(client, "bucket", "key", path)
            client.get_object.return_value = {"Body": io.BytesIO(b"same")}
            publish_arvan.verify_existing(client, "bucket", "key", path)
            client.upload_file.assert_not_called()

    def test_only_newer_build_and_name_can_ship(self):
        for candidate in [(171, "1.1.168"), (170, "1.1.169"), (172, "1.1.167")]:
            with self.assertRaises(ValueError):
                release.validate_successor((171, "1.1.167"), candidate)
        release.validate_successor((171, "1.1.167"), (172, "1.1.168"))


class DownloadTest(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name)
        self.site = self.root / "site"
        self.site.mkdir()
        self.folder = self.root / "download"
        self.folder.mkdir()
        (self.site / "en").mkdir()
        for page in (*release.HOME_PAGES, "404.html"):
            (self.site / page).write_bytes((release.ROOT / "site" / page).read_bytes())
        handler = functools.partial(http.server.SimpleHTTPRequestHandler, directory=str(self.site))
        server = http.server.ThreadingHTTPServer(("127.0.0.1", 0), handler)
        self.addCleanup(server.server_close)
        threading.Thread(target=server.serve_forever, daemon=True).start()
        self.addCleanup(server.shutdown)
        self.base = f"http://127.0.0.1:{server.server_port}"

    def fetch(self, path):
        with urllib.request.urlopen(self.base + path, timeout=5) as response:
            return response.read()

    def check_pages(self, name):
        for page in ("/", "/en/index.html", "/404.html"):
            html = self.fetch(page).decode()
            links = re.findall(r'href="(/download/[^"]+)" download', html)
            self.assertEqual(links, ["/download/" + name] if name and page != "/404.html" else [])
            if page == "/404.html":
                self.assertIn('href="/#get"', html)
            elif not name:
                self.assertIn("به‌زودی" if page == "/" else "Coming soon", html)
            elif page.startswith("/en/"):
                self.assertIn(" MB · ", html)
                self.assertEqual("Extract the ZIP" in html, name.endswith(".zip"))

    @patch.object(release, "version", return_value="1.1.145")
    def test_static_download_and_replacement(self, verify):
        apk = self.folder / "app.apk"
        apk.write_bytes(b"first")
        name = release.prepare(self.root)
        self.check_pages(name)
        self.assertEqual(self.fetch("/download/" + name), b"first")
        apk.write_bytes(b"second")
        self.assertNotEqual(name, release.prepare(self.root))
        guide = self.folder / "راهنما" / "guide.txt"
        guide.parent.mkdir()
        guide.write_bytes(b"read me")
        with self.assertRaisesRegex(ValueError, "include"):
            release.prepare(self.root)
        name = release.prepare(self.root, ["راهنما/guide.txt"])
        self.check_pages(name)
        with zipfile.ZipFile(io.BytesIO(self.fetch("/download/" + name))) as archive:
            self.assertEqual(archive.read("app.apk"), b"second")
            self.assertEqual(archive.read("راهنما/guide.txt"), b"read me")
            self.assertEqual(len(archive.namelist()), 2)
        apk.unlink()
        guide.unlink()
        self.assertIsNone(release.prepare(self.root))
        self.check_pages(None)
        self.assertEqual(list((self.site / "download").iterdir()), [])

    def test_rejection_preserves_pages(self):
        original = (self.site / "index.html").read_bytes()
        (self.folder / "app.apk").write_bytes(b"invalid")
        with patch.object(release, "version", side_effect=ValueError), self.assertRaises(ValueError):
            release.prepare(self.root)
        self.assertEqual(original, (self.site / "index.html").read_bytes())
        (self.folder / ".env").touch()
        with self.assertRaises(ValueError):
            release.collect(self.folder)

    def test_invalid_packages(self):
        for package, extra in [('ir.metromax.admin', ''), ('ir.metromax', 'application-debuggable'),
                               ('ir.metromax', '')]:
            info = f"package: name='{package}' versionCode='1' versionName='1.0'\n{extra}"
            with patch.object(release.subprocess, 'check_output', side_effect=[info.encode(), b'bad cert']):
                with self.assertRaises(ValueError):
                    release.version(self.folder / 'renamed.apk')

    def test_malformed_template(self):
        with self.assertRaises(ValueError):
            release.render('<!-- download:nav -->', None, '')

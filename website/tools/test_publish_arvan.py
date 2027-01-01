"""Publish real templates to an in-memory bucket without credentials."""
import shutil
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

import prepare_download as release
import publish_arvan as publisher


class Bucket:
    def __init__(self):
        self.keys = {}
        self.missing = False

    def upload_file(self, path, bucket, key, ExtraArgs):
        self.keys[key] = (Path(path).stat().st_size, ExtraArgs)

    def head_object(self, Bucket, Key):
        if self.missing:
            raise FileNotFoundError(Key)
        return {"ContentLength": self.keys[Key][0]}


class PublishTest(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name)
        self.site = self.root / "site"
        for key in publisher.PUBLIC_FILES:
            dest = self.site / key
            dest.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(publisher.SITE / key, dest)
        self.folder = self.root / "download"
        self.folder.mkdir()
        self.s3 = Bucket()
        signer = patch.object(release, "version", return_value="1.2")
        self.verify = signer.start()
        self.addCleanup(signer.stop)

    def run_publish(self):
        publisher.publish(self.s3, "test", self.site)
        keys = list(self.s3.keys)
        self.assertEqual(keys[-4:], ["index.html", "sw.js", "robots.txt", "sitemap.xml"])
        self.assertEqual(set(keys), set(publisher.PUBLIC_FILES) | set(self.downloads()))

    def downloads(self):
        return [k for k in self.s3.keys if k.startswith("download/")]

    def package(self):
        (self.folder / "user.apk").write_bytes(b"fixture")
        return release.prepare(self.root)

    def test_empty_ignores_stray_files(self):
        release.prepare(self.root)
        for key in ["download/admin.apk", "private.txt", "assets/extra.png"]:
            (self.site / key).write_bytes(b"fixture")
        self.run_publish()
        self.assertFalse(self.downloads())

    def test_missing_english_download_stops_publish(self):
        home = self.site / "en/index.html"
        original = home.read_bytes()
        self.package()
        home.write_bytes(original)
        with self.assertRaises(ValueError):
            self.run_publish()
        self.assertFalse(self.s3.keys)

    def test_page_only_update_never_uploads_or_replaces_download(self):
        import io
        key = "download/" + self.package()
        verified = (self.site / key).read_bytes()
        self.s3.get_object = lambda Bucket, Key: {"Body": io.BytesIO(verified)}
        self.s3.head_object = lambda Bucket, Key: {"ContentLength": len(verified)}
        publisher.publish(self.s3, "test", self.site, reuse=True)
        self.assertIn("index.html", self.s3.keys)
        self.assertNotIn(key, self.s3.keys)
        self.s3.keys.clear()
        self.s3.get_object = lambda Bucket, Key: {"Body": io.BytesIO(b"other")}
        with self.assertRaises(ValueError):
            publisher.publish(self.s3, "test", self.site, reuse=True)
        self.assertFalse(self.s3.keys)

    def test_manifest_failure_keeps_home_page(self):
        key = "download/" + self.package()
        with patch("update_manifest.publish_manifest", side_effect=ValueError("remote mismatch")) as verify:
            with self.assertRaises(ValueError):
                publisher.publish(self.s3, "test", self.site,
                                  manifest={"url": "https://metromaxiran.ir/" + key})
            verify.assert_called_once()
            self.assertEqual(list(self.s3.keys), [key])

    def test_wrong_manifest_rejected_before_upload(self):
        self.package()
        with self.assertRaises(ValueError):
            publisher.publish(self.s3, "test", self.site, manifest={"url": "https://example.invalid/other.apk"})
        self.assertFalse(self.s3.keys)

    def test_single(self):
        key = "download/" + self.package()
        self.run_publish()
        self.assertEqual(next(iter(self.s3.keys)), key)
        self.assertEqual(self.s3.keys[key][1]["ContentType"], "application/vnd.android.package-archive")

    def test_zip(self):
        (self.folder / "second.apk").write_bytes(b"second")
        key = "download/" + self.package()
        self.run_publish()
        self.assertEqual(next(iter(self.s3.keys)), key)
        self.assertEqual(self.s3.keys[key][1]["ContentType"], "application/zip")
        self.assertEqual(self.verify.call_count, 4)

    def test_missing_destination(self):
        self.package()
        self.s3.missing = True
        with self.assertRaisesRegex(RuntimeError, "مقصد"):
            self.run_publish()
        self.assertEqual(list(self.s3.keys), self.downloads())

    def test_missing_source(self):
        (self.site / "download" / self.package()).unlink()
        with self.assertRaises(ValueError):
            self.run_publish()
        self.assertFalse(self.s3.keys)

    def test_replaced_binary(self):
        (self.site / "download" / self.package()).write_bytes(b"replaced")
        with self.assertRaises(ValueError):
            self.run_publish()
        self.assertFalse(self.s3.keys)

    def test_disallowed_package(self):
        self.package()
        self.verify.side_effect = ValueError("admin")
        with self.assertRaisesRegex(ValueError, "admin"):
            self.run_publish()
        self.assertFalse(self.s3.keys)

    def test_attachment_requires_explicit_review_again(self):
        (self.folder / "user.apk").write_bytes(b"fixture")
        (self.folder / "guide.txt").write_text("guide")
        release.prepare(self.root, ["guide.txt"])
        with self.assertRaisesRegex(ValueError, "include"):
            self.run_publish()
        self.assertFalse(self.s3.keys)
        publisher.publish(self.s3, "test", self.site, include=["guide.txt"])
        self.assertTrue(self.downloads()[0].endswith(".zip"))

    def test_incomplete_upload(self):
        self.package()
        with patch.object(self.s3, "head_object", return_value={"ContentLength": 0}):
            with self.assertRaisesRegex(RuntimeError, "حجم"):
                self.run_publish()
        self.assertEqual(list(self.s3.keys), self.downloads())

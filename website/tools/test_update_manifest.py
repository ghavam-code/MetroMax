import hashlib
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
import update_manifest as m


class TestManifest(unittest.TestCase):
    @patch.object(m.release, "identity", return_value=(182, "1.1.178"))
    def test_exact_hash_code_and_size(self, identity):
        with tempfile.TemporaryDirectory() as tmp:
            sha = hashlib.sha256(b"test").hexdigest()
            f = Path(tmp) / f"MetroMax-1.1.178-{sha[:16]}.apk"
            f.write_bytes(b"test")
            data = m.metadata(f)
            self.assertEqual((data["version_code"], data["size_bytes"], data["sha256"]), (182, 4, sha))
            self.assertEqual(data["url"], m.ORIGIN + "download/" + f.name)
            f.write_bytes(b"tampered")
            with self.assertRaises(ValueError):
                m.metadata(f)

    @patch.object(m.release, "identity", side_effect=ValueError("Invalid signer"))
    def test_invalid_identity(self, identity):
        with self.assertRaises(ValueError):
            m.metadata(Path("fake.apk"))

class RemoteTests(unittest.TestCase):
    def test_partial_or_mismatched_download_never_accepted(self):
        import io
        import json
        class Response(io.BytesIO):
            status = 200
        info = dict(url=m.ORIGIN + "download/test.apk", size_bytes=4, sha256=hashlib.sha256(b"good").hexdigest())
        for data in (b"go", b"fail", b"large"):
            with patch.object(m.urllib.request, "build_opener") as factory:
                factory.return_value.open.return_value = Response(data)
                with self.assertRaises(ValueError):
                    m.verify_public(info)
        for obj in ({}, info):
            with patch.object(m.urllib.request, "build_opener") as factory:
                factory.return_value.open.side_effect = [Response(b"good"), Response(json.dumps(obj).encode())]
                if not obj:
                    with self.assertRaises(ValueError):
                        m.verify_public(info)
                else:
                    m.verify_public(info)

    def test_redirect_refused(self):
        self.assertIsNone(m.NoRedirect().redirect_request(None, None, 302, "", {}, "http://example.invalid"))

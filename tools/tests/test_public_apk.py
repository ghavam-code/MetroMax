import tempfile
import unittest
from pathlib import Path
from zipfile import ZipFile

from apk_size import public_audit


class PublicApkTest(unittest.TestCase):
    def test_scans_secondary_dex_manifest_assets_and_mapping(self):
        with tempfile.TemporaryDirectory() as temp:
            apk = Path(temp) / "fixture.apk"
            mapping = Path(temp) / "mapping.txt"
            mapping.write_text("ir.metromax.online.UploadWorker -> a.b:\n", encoding="utf-8")
            with ZipFile(apk, "w") as archive:
                archive.writestr("AndroidManifest.xml", "app.recordings".encode("utf-16le"))
                archive.writestr("classes2.dex", b"upload-collected-data")
                archive.writestr("assets/map/sample.bin", b"sample")
            result = public_audit(apk, mapping)
            self.assertTrue(result["recording_provider"])
            self.assertEqual(["upload-collected-data"], result["dex_markers"])
            self.assertEqual(["assets/map/sample.bin"], result["reference_paths"])
            self.assertEqual(["ir.metromax.online.UploadWorker"], result["mapping_classes"])

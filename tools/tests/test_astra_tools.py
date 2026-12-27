"""Local-only checks for measurements, typed payloads and restore boundaries."""
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from zipfile import ZipFile

import apk_size
import perf_phone
from publish.reference_catalog import encode


class ToolTests(unittest.TestCase):
    def test_restore_destination_must_be_explicit_and_local(self):
        from publish.restore_mm_reference import refuse_remote
        refuse_remote("postgresql://127.0.0.1:23456/postgres")
        for dsn in ("host=example.invalid dbname=test", "dbname=test",
                    "postgresql://localhost/test?hostaddr=192.0.2.1",
                    "postgresql://localhost/test?host=example.invalid"):
            with self.assertRaises(SystemExit):
                refuse_remote(dsn)

    def test_typed_values_never_collapse(self):
        self.assertEqual(6, len({encode(v) for v in (0, 0.0, "0", "", None, False)}))

    def test_frame_and_memory_summary(self):
        values = perf_phone.metrics(
            "Total frames rendered: 50\nJanky frames: 2 (4.0%)\n50th percentile: 12ms\n95th percentile: 44ms",
            "TOTAL PSS: 10000\nNative Heap: 2000\nGraphics: 3456",
        )
        self.assertEqual((50, 4, 12, 44, 10000, 2000, 3456), tuple(
            values[k] for k in ("frames", "jank_pct", "p50_ms", "p95_ms", "pss_kb", "native_kb", "graphics_kb")))

    def test_static_window_has_no_percentiles(self):
        self.assertIsNone(perf_phone.metrics("Total frames rendered: 0\n95th percentile: 0ms", "")["p95_ms"])

    def test_apk_categories(self):
        with TemporaryDirectory() as folder:
            path = Path(folder) / "test.apk"
            with ZipFile(path, "w") as apk:
                apk.writestr("classes.dex", b"xx")
                apk.writestr("assets/map/a.bin", b"xyz")
                apk.writestr("lib/arm64-v8a/libexample.so", b"a")
            result = apk_size.measure(path)
            self.assertEqual({"dex": 2, "map": 3, "native/arm64-v8a": 1}, result["raw"])
            self.assertEqual(result["packed"], result["raw"])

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

    def test_thread_churn_and_trace_scope(self):
        before = {"1": (0, 0, "main"), "2": (3, 5, "old")}
        after = {"1": (3000000, 4, "main"), "3": (2, 1, "new")}
        self.assertEqual([dict(thread="main", cpu_ms=3, dispatches=4)], perf_phone.thread_delta(before, after))
        trace = "sched_wakeup: comm=test pid=1 prio=120\nsched_wakeup: comm=other pid=9 prio=120"
        self.assertEqual({"main": 1}, perf_phone.trace_summary(trace, before)["wakeups"])
        self.assertIsNone(perf_phone.trace_summary("", before)["wakeups"])

    def test_frame_and_memory_summary(self):
        values = perf_phone.metrics(
            "Total frames rendered: 50\nJanky frames: 2 (4.0%)\n50th percentile: 12ms\n95th percentile: 44ms",
            "TOTAL PSS: 10000\nNative Heap: 2000\nGraphics: 3456",
        )
        self.assertEqual((50, 4, 12, 44, 10000, 2000, 3456), tuple(
            values[k] for k in ("frames", "jank_pct", "p50_ms", "p95_ms", "pss_kb", "native_kb", "graphics_kb")))

    def test_hardware_report_requires_a_state(self):
        from alarm_phone import state
        self.assertTrue(state("mIsVibrating=true, mCurrentAmplitude=0.1"))
        self.assertFalse(state("mIsVibrating=false"))
        with self.assertRaises(RuntimeError):
            state("permission denied")

    def test_art_summary_uses_cpu_not_wall_time(self):
        import struct
        from art_summary import summarize
        head = b"*version\n3\ndata-file-overflow=false\nclock=dual\n*threads\n1\tmain\n*methods\n0x4\tir.metromax.Map\tdraw\t()V\n*end\n"
        data = b"SLOW\x03\x00\x20\x00" + bytes(24)
        data += struct.pack("<HIII", 1, 4, 10, 100) + struct.pack("<HIII", 1, 5, 15, 250)
        self.assertEqual([("ir.metromax.Map.draw", 5)], summarize(head + data)["app_inclusive_us"])

    def test_memory_split(self):
        row = perf_phone.metrics("", " TOTAL 120 90 10 0 250\n .dex mmap 54 0\nCode: ۶۰\nTOTAL RSS: 250")
        self.assertEqual([90, 10, 54, 60, 250], [row[key + "_kb"] for key in
                         ("private_dirty", "private_clean", "dex", "code", "rss")])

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

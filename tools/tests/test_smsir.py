"""No database, credentials, or SMS delivery required."""
from contextlib import redirect_stdout
from io import StringIO
from pathlib import Path
import tempfile
import unittest
from unittest.mock import Mock

from publish.install_smsir_secrets import install, read_smsir
from publish.probe_smsir import probe


class SmsirTest(unittest.TestCase):
    def config(self, key="mock-value", tid="413196", param="CODE"):
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "settings"
            path.write_text(f"api_key={key}\ntemplate_id={tid}\nparameter={param}", encoding="utf-8-sig")
            return read_smsir(path)

    def test_bad_settings(self):
        for args in [("",), ("PASTE_FULL_KEY_HERE",), ("bad key",), ("one\napi_key=two",),
                     ("mock", "0"), ("mock", "413196", "#CODE#")]:
            with self.assertRaises(ValueError):
                self.config(*args)

    def test_dry_run_and_upsert(self):
        cur = Mock()
        cur.fetchall.return_value = [("smsir_api_key", "id")]
        output = StringIO()
        with redirect_stdout(output):
            settings = self.config()
            install(cur, settings, False)
            self.assertEqual(cur.execute.call_count, 1)
            install(cur, settings, True)
        self.assertNotIn("mock-value", output.getvalue())
        self.assertEqual(cur.execute.call_args_list[-2].args[1], ("id", "mock-value"))
        self.assertEqual(cur.execute.call_args.args[1], ("413196", "smsir_template_id"))

    def test_probe(self):
        for flags, result, expected in [
            ((False, True, True), None, False),
            ((True, True, True), (401, False), False),
            ((True, True, False), (200, True), False),
            ((True, True, True), (200, True), True),
        ]:
            cur = Mock()
            cur.fetchone.side_effect = [flags, result]
            with redirect_stdout(StringIO()):
                self.assertEqual(probe(cur), expected)
            self.assertEqual(cur.execute.call_count, 3 if flags[0] else 1)

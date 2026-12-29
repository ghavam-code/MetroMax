"""Local checks for the Firebase connect helper. No network and no token."""
import importlib.util
import unittest
from pathlib import Path

PATH = Path(__file__).resolve().parents[1] / "firebase" / "connect.py"
SPEC = importlib.util.spec_from_file_location("firebase_connect", PATH)
connect = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(connect)


class FirebaseConnectTest(unittest.TestCase):
    def test_loopback_dns_is_an_intercept(self):
        self.assertTrue(connect.local_intercept(["127.111.28.31"]))
        self.assertFalse(connect.local_intercept(["142.250.1.1"]))

    def test_tokens_are_not_printable(self):
        hidden = connect.redact({"access_token": "ya29.secret", "nested": ["Bearer abc", "ok"]})
        self.assertEqual(hidden["access_token"], "<redacted>")
        self.assertEqual(hidden["nested"][0], "<redacted>")
        self.assertEqual(hidden["nested"][1], "ok")
        self.assertEqual(connect.redact("ya29.secret"), "<redacted>")

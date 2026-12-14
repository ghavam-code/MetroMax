"""Exercise the local installer without a signing key or device."""
import unittest
from unittest.mock import patch

import install_android as installer


class InstallerTest(unittest.TestCase):
    def test_default_and_release_tasks(self):
        self.assertEqual(installer.tasks_for("debug", "both"),
                         [":app:assembleUserDebug", ":app:assembleAdminDebug"])
        self.assertEqual(installer.tasks_for("release", "admin"), [":app:assembleAdminRelease"])
        self.assertEqual(installer.tasks_for("release", "user"), [":app:assembleUserRelease"])

    def test_package_and_archive_names_do_not_collide(self):
        outputs = [entry for kind in ("debug", "release") for entry in installer.variants(kind, "both")]
        self.assertEqual({row[1] for row in outputs},
                         {"ir.metromax", "ir.metromax.admin", "ir.metromax.debug", "ir.metromax.admin.debug"})
        self.assertEqual(len({row[2] for row in outputs}), 4)

    @patch("install_android.command", return_value="List of devices attached\na device\nb device\nc unauthorized")
    def test_ambiguous_or_unauthorized_phone(self, _command):
        with self.assertRaises(ValueError):
            installer.select_device("adb", None)
        with self.assertRaises(ValueError):
            installer.select_device("adb", "c")
        self.assertEqual(installer.select_device("adb", "b"), "b")

    @patch("install_android.command", return_value="not signed")
    def test_missing_certificate_is_rejected(self, _command):
        with self.assertRaises(ValueError):
            installer.certificate("app.apk", "signer", {"JAVA_HOME": "jdk"})

"""Rides exported by every published app version must stay importable."""
import unittest

from metro_tools import intake


class IntakeFormatsTest(unittest.TestCase):
    def test_current_and_pre_rename_exports_are_accepted(self):
        # 1.1.43 renamed the app (ir.metroyab -> ir.metromax); older exports and the rows already in
        # phone_uploads still say "metroyab.export.v1".
        self.assertIn("metromax.export.v1", intake.ACCEPTED_FORMATS)
        self.assertIn("metroyab.export.v1", intake.ACCEPTED_FORMATS)


if __name__ == "__main__":
    unittest.main()

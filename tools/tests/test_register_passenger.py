import unittest

from register_passenger import credential, identity


class RegistrationTest(unittest.TestCase):
    def test_leading_zeros_and_persian_digits(self):
        self.assertEqual(identity("۰۰۱۳۵۴۲۴۱۹", "۰۹۱۲۱۱۱۱۱۱۱"), ("0013542419", "09121111111"))

    def test_reject_invalid_identity(self):
        for national, mobile in [("0000000000", "09121111111"), ("0013542418", "09121111111"),
                                 ("0013542419", "9121111111")]:
            with self.assertRaises(ValueError):
                identity(national, mobile)

    def test_password_limits(self):
        self.assertEqual(len(credential("")), 28)
        self.assertNotEqual(credential(""), credential(""))
        self.assertEqual(credential("ش" * 36), "ش" * 36)
        for value in ["x" * 11, "ش" * 37, " " * 12, "x" * 12 + "\0"]:
            with self.assertRaises(ValueError):
                credential(value)

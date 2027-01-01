import unittest
import phone


class TestPhone(unittest.TestCase):
    def test_masked_honor_channel_requires_navigation(self):
        text = "NotificationRecord(pkg=ir.metromax.debug id=1 Notification(channel=*** category=navigation))"
        self.assertTrue(phone.live(text, "ir.metromax.debug"))
        self.assertFalse(phone.live(text.replace("navigation", "message"), "ir.metromax.debug"))

    def test_only_aggregate(self):
        self.assertEqual(phone.health('<map><long name="dark" value="8"/><string name="token">private</string></map>'), {"dark": 8})

    def test_exact_package(self):
        sample = "NotificationRecord(pkg=ir.metromax.debug id=1 Notification(channel=live))"
        self.assertTrue(phone.live(sample, "ir.metromax.debug"))
        self.assertFalse(phone.live(sample, "ir.metromax"))

    def test_service_alone_does_not_pass(self):
        first = dict(foreground=True, live=True, asleep=False, permission=True, locationType=True,
                     health=dict(pid=21, status="running", written=1, seconds=1, dark=0))
        second = dict(first, asleep=True, live=False)
        self.assertEqual(phone.verdict([first, second], True), "FAILED")
        second["health"] = dict(first["health"], seconds=61, dark=15, written=61)
        self.assertEqual(phone.verdict([first, second], True), "PASSED")
        self.assertEqual(phone.verdict([first, dict(second, live=True)], True), "NOT RUN")

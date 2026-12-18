"""Pure checks for the account worker. No database and no network."""
import importlib.util
import unittest
from pathlib import Path

_path = Path(__file__).resolve().parents[1] / "publish" / "account_worker.py"
_spec = importlib.util.spec_from_file_location("account_worker", _path)
worker = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(worker)


class AccountWorkerTest(unittest.TestCase):
    def test_local_connection_does_not_demand_a_public_certificate(self):
        self.assertEqual(worker.ssl_args("postgresql://localhost/metromax"), {"sslmode": "prefer"})
        self.assertEqual(worker.ssl_args("host=127.0.0.1 dbname=metromax"), {"sslmode": "prefer"})

    def test_remote_connection_verifies_the_certificate(self):
        self.assertEqual(
            worker.ssl_args("postgresql://db.example.com/metromax"),
            {"sslmode": "verify-full"},
        )
        self.assertEqual(worker.ssl_args("postgresql://db.example.com/metromax?sslmode=require"), {})

    def test_hosted_database_stays_closed_without_permission(self):
        dsn = "postgresql://db.supabase.co/postgres"
        self.assertIsNotNone(worker.refuse_hosted(dsn, False))
        self.assertIsNone(worker.refuse_hosted(dsn, True))

    def test_retry_delay_grows_and_then_stops(self):
        self.assertEqual(worker.next_delay(1), 2)
        self.assertEqual(worker.next_delay(2), 4)
        self.assertEqual(worker.next_delay(8), 60)

    def test_halted_queue_waits_instead_of_spinning(self):
        self.assertTrue(worker.should_sleep({"halted": True, "queued": 4}))
        self.assertFalse(worker.should_sleep({"halted": False, "queued": 2}))
        self.assertTrue(worker.should_sleep({"halted": False, "queued": 0}))


if __name__ == "__main__":
    unittest.main()

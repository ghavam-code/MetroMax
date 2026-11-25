"""Checks administrator tooling with a fake connection so no test can reach Supabase."""
import contextlib
import importlib.util
import io
from pathlib import Path
import sys
import unittest
from unittest.mock import MagicMock, patch


PUBLISH = Path(__file__).resolve().parents[1] / "publish"


def load_script(name):
    """Load the CLI without importing the real database connector."""
    spec = importlib.util.spec_from_file_location(name, PUBLISH / f"{name}.py")
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


class AdminAccessTest(unittest.TestCase):
    """Exercise preview, grant and failure paths through the same entry points as the CLI."""

    def setUp(self):
        self.connector = MagicMock()
        self.conn = self.connector.connect.return_value.__enter__.return_value
        self.cur = self.conn.cursor.return_value.__enter__.return_value
        self.modules = patch.dict(sys.modules, {"online_db": self.connector})
        self.modules.start()
        self.addCleanup(self.modules.stop)
        self.grant = load_script("grant_admin")
        self.apply = load_script("apply_admin_access")

    def run_cli(self, module, args):
        """Capture output while allowing errors to propagate for assertions."""
        output = io.StringIO()
        with contextlib.redirect_stdout(output):
            module.main(args)
        return output.getvalue()

    def test_previews_print_exact_sql_without_connecting(self):
        expected = (PUBLISH / "admin_access.sql").read_text(encoding="utf-8")
        self.assertEqual(expected, self.run_cli(self.apply, []))
        self.assertEqual(expected, self.run_cli(self.grant, ["--sql"]))
        self.connector.connect.assert_not_called()

    def test_apply_requires_yes_and_uses_one_transaction(self):
        output = self.run_cli(self.apply, ["--yes"])
        self.conn.transaction.assert_called_once_with()
        self.cur.execute.assert_called_once_with(self.apply.SQL_PATH.read_text(encoding="utf-8"))
        self.conn.transaction.return_value.__exit__.assert_called_once_with(None, None, None)
        self.assertIn("applied", output)

    def test_apply_failure_exits_transaction_with_error(self):
        self.cur.execute.side_effect = RuntimeError("SQL failed")
        with self.assertRaisesRegex(RuntimeError, "SQL failed"):
            self.run_cli(self.apply, ["--yes"])
        exit_args = self.conn.transaction.return_value.__exit__.call_args.args
        self.assertIs(RuntimeError, exit_args[0])

    def test_grant_uses_parameters_and_reports_new_membership(self):
        email = "quote'@example.com"
        self.cur.fetchall.side_effect = [[("user-id", email)], [("user-id", email, "added-at")]]
        self.cur.fetchone.return_value = ("user-id",)
        output = self.run_cli(self.grant, ["--email", email])
        calls = self.cur.execute.call_args_list
        self.assertEqual((email,), calls[0].args[1])
        self.assertNotIn(email, calls[0].args[0])
        self.assertEqual(("user-id", email), calls[1].args[1])
        self.assertIn("on conflict (user_id) do nothing", calls[1].args[0])
        self.assertIn("Administrator added:", output)
        self.assertIn(email, output)

    def test_repeated_grant_reports_existing_membership(self):
        self.cur.fetchall.side_effect = [[("user-id", "user@example.com")],
                                        [("user-id", "original@example.com", "original-time")]]
        self.cur.fetchone.return_value = None
        output = self.run_cli(self.grant, ["--email", "user@example.com"])
        self.assertIn("Already an administrator:", output)
        self.assertIn("original@example.com", output)
        self.assertIn("original-time", output)

    def test_missing_user_explains_dashboard_step_without_inserting(self):
        self.cur.fetchall.return_value = []
        error = io.StringIO()
        with contextlib.redirect_stderr(error), self.assertRaises(SystemExit) as raised:
            self.run_cli(self.grant, ["--email", "missing@example.com"])
        self.assertEqual(1, raised.exception.code)
        self.assertIn("Authentication -> Users -> Add user", error.getvalue())
        self.assertTrue(error.getvalue().isascii())
        self.assertEqual(1, self.cur.execute.call_count)

    def test_ambiguous_email_does_not_grant_multiple_accounts(self):
        self.cur.fetchall.return_value = [("first", "user@example.com"), ("second", "USER@example.com")]
        with contextlib.redirect_stderr(io.StringIO()), self.assertRaises(SystemExit):
            self.run_cli(self.grant, ["--email", "user@example.com"])
        self.assertEqual(1, self.cur.execute.call_count)

    def test_list_only_reads_and_prints_memberships(self):
        self.cur.fetchall.return_value = [("user-id", "user@example.com", "added-at")]
        output = self.run_cli(self.grant, ["--list"])
        self.cur.execute.assert_called_once_with(
            "select user_id, email, added_at from public.administrators order by email, user_id")
        self.assertIn("user-id\tuser@example.com\tadded-at", output)

    def test_conflicting_or_missing_actions_never_connect(self):
        for args in ([], ["--sql", "--email", "user@example.com"], ["--list", "--sql"]):
            with contextlib.redirect_stderr(io.StringIO()), self.assertRaises(SystemExit):
                self.run_cli(self.grant, args)
        with contextlib.redirect_stderr(io.StringIO()), self.assertRaises(SystemExit):
            self.run_cli(self.apply, ["--ye"])
        self.connector.connect.assert_not_called()


if __name__ == "__main__":
    unittest.main()

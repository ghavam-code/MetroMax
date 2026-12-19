"""Verify the account migration's fixed scope and read-only default."""
import importlib.util
from pathlib import Path
import unittest
from unittest.mock import patch, call, MagicMock
import sys

path = Path(__file__).resolve().parents[1] / "publish" / "apply_account_v4.py"
spec = importlib.util.spec_from_file_location("apply_account_v4", path)
migration = importlib.util.module_from_spec(spec)
spec.loader.exec_module(migration)


class AccountMigrationTest(unittest.TestCase):
    def test_only_account_files_are_applied(self):
        cursor = MagicMock()
        migration.apply(cursor)
        expected = [call((path.parent / name).read_text(encoding="utf-8"))
                    for name in migration.FILES]
        expected.append(call("update metromax_private.account_budget set halted=true"))
        self.assertEqual(cursor.execute.call_args_list, expected)
        self.assertNotIn("schema_v2.sql", migration.FILES)

    def test_dry_run_never_executes_migration(self):
        connection = MagicMock()
        db = connection.__enter__.return_value
        cursor = db.cursor.return_value.__enter__.return_value
        online = MagicMock()
        online.connect.return_value = connection
        with (
            patch.dict(sys.modules, {"online_db": online}),
            patch.object(sys, "argv", ["apply_account_v4.py", "--dry-run"]),
            patch.object(migration, "preflight", return_value=False),
            patch.object(migration, "apply") as apply,
        ):
            self.assertEqual(migration.main(), 0)
        apply.assert_not_called()
        cursor.execute.assert_called_once_with("set transaction read only")
        db.rollback.assert_called_once()


if __name__ == "__main__":
    unittest.main()

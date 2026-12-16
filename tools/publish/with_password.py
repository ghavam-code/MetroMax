"""Runs one of the tools/publish scripts with ONLINE_DB_PASSWORD taken from database_abraarvan.txt
(git-ignored), so the password is never typed, printed or put in the shell history:

    python tools/publish/with_password.py inventory.py [args...]
"""
from __future__ import annotations

import os
import subprocess
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
SECRETS = HERE.parents[1] / "database_abraarvan.txt"


def password() -> str:
    """Password line that follows the 'Password:' label in database_abraarvan.txt."""
    lines = [line.strip() for line in SECRETS.read_text(encoding="utf-8").splitlines()]
    for i, line in enumerate(lines):
        if line == "Password:" and i + 1 < len(lines):
            return lines[i + 1]
    sys.exit("no Password: line in database_abraarvan.txt")


def main() -> None:
    if len(sys.argv) < 2:
        sys.exit(__doc__)
    secret = password()
    # ONLINE_DB_PASSWORD is the real name; SUPABASE_PASSWORD kept so older scripts still see a password.
    env = dict(os.environ, ONLINE_DB_PASSWORD=secret, SUPABASE_PASSWORD=secret)
    sys.exit(subprocess.call([sys.executable, str(HERE / sys.argv[1]), *sys.argv[2:]], env=env, cwd=HERE))


if __name__ == "__main__":
    main()

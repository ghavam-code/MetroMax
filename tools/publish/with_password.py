"""Runs one of the tools/publish scripts with SUPABASE_PASSWORD taken from the owner's database-connection.txt
(git-ignored), so the password is never typed, printed or put in the shell history:

    python tools/publish/with_password.py backup_supabase.py [args...]
"""
import os
import re
import subprocess
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
SECRETS = HERE.parents[1] / "database-connection.txt"


def password() -> str:
    for line in SECRETS.read_text(encoding="utf-8").splitlines():
        match = re.match(r"\s*password\s*[:=]\s*(\S+)", line, re.IGNORECASE)
        if match:
            return match.group(1)
    sys.exit("no password line in database-connection.txt")


def main() -> None:
    if len(sys.argv) < 2:
        sys.exit(__doc__)
    env = dict(os.environ, SUPABASE_PASSWORD=password())
    sys.exit(subprocess.call([sys.executable, str(HERE / sys.argv[1]), *sys.argv[2:]], env=env, cwd=HERE))


if __name__ == "__main__":
    main()

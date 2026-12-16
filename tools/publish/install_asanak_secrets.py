"""Puts Asanak SMS credentials into Supabase Vault, printing none of them:
- asanak_username / asanak_password / asanak_template_id from asanak.txt at the repository root (git-ignored).

    python tools/publish/with_password.py install_asanak_secrets.py          # says what is there and what would change
    python tools/publish/with_password.py install_asanak_secrets.py --yes    # writes
"""
import re
import sys
from pathlib import Path

from online_db import connect

REPO = Path(__file__).resolve().parents[2]
NAMES = ("asanak_username", "asanak_password", "asanak_template_id")


def read_asanak() -> dict[str, str]:
    text = (REPO / "asanak.txt").read_text(encoding="utf-8")
    values: dict[str, str] = {}
    for key in ("username", "password", "template_id"):
        found = re.findall(rf"(?m)^{key}=(\S+)\s*$", text)
        assert len(found) == 1, f"expected exactly one {key}=… line in asanak.txt"
        values[key] = found[0]
    assert values["template_id"].isdigit(), "template_id must be an integer"
    return values


def main() -> None:
    write = "--yes" in sys.argv
    values = read_asanak()
    wanted = {
        "asanak_username": values["username"],
        "asanak_password": values["password"],
        "asanak_template_id": values["template_id"],
    }
    with connect() as conn, conn.cursor() as cur:
        cur.execute("select name, id from vault.secrets where name = any(%s)", (list(NAMES),))
        have = dict(cur.fetchall())
        for name in NAMES:
            if name in have:
                print(f"{name}: there; will replace from asanak.txt")
                if write:
                    cur.execute("select vault.update_secret(%s, %s)", (have[name], wanted[name]))
            else:
                print(f"{name}: will be stored")
                if write:
                    cur.execute("select vault.create_secret(%s, %s)", (wanted[name], name))
        if write:
            conn.commit()
            print("written")
        else:
            print("nothing written; add --yes")


if __name__ == "__main__":
    main()

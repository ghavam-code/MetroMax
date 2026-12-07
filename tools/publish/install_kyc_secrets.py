"""Puts the secrets of verification step 1 into Supabase Vault, printing none of them:
- ehrazino_api_key: the Shahkar key, read from shahkar.txt at the repository root (git-ignored);
- kyc_seal_key / kyc_hmac_key: made here once (random), to seal the mobile and national code and to look them up.
  They are never replaced once there: a new one would make the stored numbers unreadable.

    python tools/publish/with_password.py install_kyc_secrets.py          # says what is there and what would change
    python tools/publish/with_password.py install_kyc_secrets.py --yes    # writes
"""
import re
import secrets
import sys
from pathlib import Path

from online_db import connect

REPO = Path(__file__).resolve().parents[2]


def api_key() -> str:
    found = re.findall(r"ehr_live_[A-Za-z0-9_\-]+", (REPO / "shahkar.txt").read_text(encoding="utf-8"))
    keys = [k for k in found if not k.endswith("_")]   # the docs' "ehr_live_…" examples are cut short
    assert len(set(keys)) == 1, "expected exactly one Ehrazino key in shahkar.txt"
    return keys[0]


def main() -> None:
    write = "--yes" in sys.argv
    key = api_key()
    with connect() as conn, conn.cursor() as cur:
        cur.execute("select name, id from vault.secrets where name in ('ehrazino_api_key', 'kyc_seal_key', 'kyc_hmac_key')")
        have = dict(cur.fetchall())
        for name in ("kyc_seal_key", "kyc_hmac_key"):
            if name in have:
                print(f"{name}: already there (kept)")
            else:
                print(f"{name}: will be made")
                if write:
                    cur.execute("select vault.create_secret(%s, %s)", (secrets.token_hex(32), name))
        if "ehrazino_api_key" in have:
            print("ehrazino_api_key: there; replaced with the one in shahkar.txt")
            if write:
                cur.execute("select vault.update_secret(%s, %s)", (have["ehrazino_api_key"], key))
        else:
            print("ehrazino_api_key: will be stored")
            if write:
                cur.execute("select vault.create_secret(%s, %s)", (key, "ehrazino_api_key"))
        if write:
            conn.commit()
            print("written")
        else:
            print("nothing written; add --yes")


if __name__ == "__main__":
    main()

"""Applies deliver_sms_asanak.sql on the live database (replaces the stub).

    python tools/publish/with_password.py apply_deliver_sms.py          # dry: prints nothing written
    python tools/publish/with_password.py apply_deliver_sms.py --yes    # applies and commits
"""
import sys
from pathlib import Path

from online_db import connect

HERE = Path(__file__).resolve().parent


def main() -> None:
    write = "--yes" in sys.argv
    sql = (HERE / "deliver_sms_asanak.sql").read_text(encoding="utf-8")
    with connect() as conn, conn.cursor() as cur:
        if write:
            cur.execute(sql)
            conn.commit()
            print("deliver_sms_asanak applied")
        else:
            print("nothing written; add --yes")


if __name__ == "__main__":
    main()

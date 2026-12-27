"""Copy private mm_reference revision metadata (not payloads) into the latest public backup folder. Prints no secrets."""
import datetime as dt
from pathlib import Path

from online_db import connect

REPO = Path(__file__).resolve().parents[2]


def latest_backup() -> Path:
    folders = sorted((REPO / "backup").glob("supabase-*"))
    if not folders:
        raise SystemExit("no public backup folder")
    return folders[-1]


def main():
    out = latest_backup() / "mm_reference"
    out.mkdir(exist_ok=True)
    with connect() as conn, conn.cursor() as cur:
        cur.execute("select digest, data_version, created_at from mm_reference.revision order by created_at")
        rows = cur.fetchall()
        (out / "revisions.txt").write_text(
            "\n".join(f"{d}\t{v}\t{t}" for d, v, t in rows) + "\n", encoding="utf-8"
        )
        cur.execute(
            "select revision, name, sha256, octet_length(payload) from mm_reference.part order by revision, name"
        )
        parts = cur.fetchall()
        (out / "parts.txt").write_text(
            "\n".join(f"{r}\t{n}\t{h}\t{s}" for r, n, h, s in parts) + "\n", encoding="utf-8"
        )
        print("backup", out.parent.name, "revisions", len(rows), "parts", len(parts), "at", dt.datetime.now().isoformat(timespec="seconds"))


if __name__ == "__main__":
    main()

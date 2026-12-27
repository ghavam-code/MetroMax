"""Restore the latest mm_reference backup into a disposable local PostgreSQL. Never contacts Supabase."""
from __future__ import annotations

import json
from pathlib import Path
from tempfile import TemporaryDirectory

from restore_mm_reference import restore

REPO = Path(__file__).resolve().parents[2]


def latest_payload_backup() -> Path:
    folders = sorted((REPO / "backup").glob("supabase-*/mm_reference"))
    ready = [p for p in folders if (p / "manifest.json").is_file() and (p / "payloads").is_dir()]
    if not ready:
        raise SystemExit("no mm_reference payload backup")
    return ready[-1]


def main() -> None:
    import pgserver

    backup = latest_payload_backup()
    with TemporaryDirectory() as temp:
        server = pgserver.get_server(Path(temp))
        try:
            result = restore(backup, server.get_uri())
        finally:
            server.cleanup()
    print(json.dumps(result, ensure_ascii=False))
    if not result["ok"]:
        raise SystemExit(1)


if __name__ == "__main__":
    main()

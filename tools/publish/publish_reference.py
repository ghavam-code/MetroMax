"""Publishes the app's metro data (android/app/src/main/assets/database/metro.db, as `export-app` made it) as a signed
bundle: phones that hold an older data_version download it, check the signature and the checksum, and use it from
their next start (docs/DATABASE_DESIGN.md §10). Nothing is sent without --yes.

    python tools/publish/with_password.py publish_reference.py           # shows what would be published
    python tools/publish/with_password.py publish_reference.py --yes     # signs, uploads, raises data_version

--min-app <versionCode>: phones older than this keep their data (a schema change needs a newer app).
"""
import hashlib
import json
import sys
from pathlib import Path

from online_db import connect
from signing import sign

REPO = Path(__file__).resolve().parents[2]
ASSETS = REPO / "android/app/src/main/assets/database"
DATASET = "network"
# The RPC answers in hex: keep the bundle well under the app's 4 MB response limit.
MAX_BYTES = 1_500_000


def message(dataset: str, version: int, checksum: str, min_app: int) -> str:
    """What is signed; the app builds the same text (online/ReferenceUpdates.kt)."""
    return f"metromax-bundle-v1|{dataset}|{version}|{checksum}|{min_app}"


def main() -> None:
    data = (ASSETS / "metro.db").read_bytes()
    version = json.loads((ASSETS / "metro.meta.json").read_text(encoding="utf-8"))["data_version"]
    min_app = int(sys.argv[sys.argv.index("--min-app") + 1]) if "--min-app" in sys.argv else 0
    checksum = hashlib.sha256(data).hexdigest()
    assert len(data) <= MAX_BYTES, f"{len(data)} bytes: too large for one answer"
    print(f"dataset {DATASET}, version {version}, {len(data)} bytes, sha256 {checksum[:16]}..., min app {min_app}")
    if "--yes" not in sys.argv:
        print("nothing was sent; add --yes to publish")
        return
    signature = sign(message(DATASET, version, checksum, min_app))
    with connect() as conn, conn.cursor() as cur:
        cur.execute("""insert into public.reference_bundle(dataset, version, data, checksum_sha256, signature, min_app_version)
                       values (%s, %s, %s, %s, %s, %s) on conflict (dataset, version) do nothing""",
                    (DATASET, version, data, checksum, signature, min_app))
        cur.execute("update public.data_version set version = greatest(version, %s), checksum_sha256 = %s, size_bytes = %s, "
                    "min_app_version = %s, updated_at = now() where dataset = %s", (version, checksum, len(data), min_app, DATASET))
        conn.commit()
    print("published")


if __name__ == "__main__":
    main()

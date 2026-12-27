"""Local preview by default. Publish only a reviewed, stored revision with --revision SHA256 --min-app CODE --yes."""

import argparse

from reference_catalog import mobile, network, read_revision, sha

DATASET = "network_rows_v1"


def message(dataset: str, version: int, checksum: str, min_app: int) -> str:
    """What is signed; the app builds the same text (online/ReferenceUpdates.kt)."""
    return f"metromax-bundle-v1|{dataset}|{version}|{checksum}|{min_app}"


def publish(cur, version, data, min_app, signature):
    """Advance the pointer only when a new matching bundle was inserted in this transaction."""
    checksum = sha(data)
    cur.execute("SELECT version FROM public.data_version WHERE dataset='network' FOR UPDATE")
    current = cur.fetchone()
    if not current or version <= current[0]:
        raise ValueError("Missing network or non-increasing data_version")
    cur.execute(
        """INSERT INTO public.reference_bundle
                   (dataset,version,data,checksum_sha256,signature,min_app_version)
                   VALUES (%s,%s,%s,%s,%s,%s)""",
        (DATASET, version, data, checksum, signature, min_app),
    )
    cur.execute(
        """UPDATE public.data_version SET version=%s,checksum_sha256=%s,size_bytes=%s,
                   min_app_version=%s,updated_at=now() WHERE dataset='network'""",
        (version, checksum, len(data), min_app),
    )


def main():
    parser = argparse.ArgumentParser(description=__doc__, allow_abbrev=False)
    parser.add_argument("--revision")
    parser.add_argument("--min-app", type=int)
    parser.add_argument("--yes", action="store_true")
    args = parser.parse_args()
    if (args.min_app is not None and args.min_app < 0) or (
        args.yes and not (args.revision and args.min_app)
    ):
        parser.error("Publishing requires --revision and an explicit positive --min-app")
    if args.revision:
        from online_db import connect

        with connect() as conn, conn.cursor() as cur:
            version, data = read_revision(cur, args.revision)
            if args.yes:
                from signing import KEY_FILE, sign

                if not KEY_FILE.is_file():
                    raise ValueError("Missing existing signing key")
                signature = sign(message(DATASET, version, sha(data), args.min_app))
                publish(cur, version, data, args.min_app, signature)
    else:
        version, tables = network()
        data = mobile(version, tables)
    import gzip
    raw = gzip.decompress(data)
    print(DATASET, version, len(data), sha(data), "min app", args.min_app)
    print("uncompressed", len(raw), sha(raw))
    print("published" if args.yes else "preview only")


if __name__ == "__main__":
    main()

"""Create independent private delivery files from one verified, immutable database revision."""
import argparse
import json
from pathlib import Path
import re
import struct

from reference_catalog import FIELDS, mobile, verified_assets, sha
from publish_reference import DATASET, message as network_message
from signing import KEY_FILE, sign

FILES = {"guide/attractions.json", "guide/stories.json", "station_search_aliases.csv",
         "database/brt_platforms.csv", "database/brt_legacy_ids.csv", "database/brt_transfers.csv"}
MAP = re.compile(r"map/(?:tehran|boundaries|(?:tabriz|isfahan|shiraz|mashhad)(?:_borders)?)\.bin")
MAX_BYTES = 8 * 1024 * 1024


def message(name, network, version, minimum, payload):
    """Bind the destination path and compatible network to prevent cross-file substitution."""
    if name not in FILES and not MAP.fullmatch(name):
        raise ValueError("Unexpected asset")
    if min(network, version, minimum, len(payload)) < 1 or len(payload) > MAX_BYTES:
        raise ValueError("Invalid asset metadata")
    return f"metromax-asset-v1|{name}|{network}|{version}|{minimum}|{len(payload)}|{sha(payload)}"


def verify_output(output, key=None):
    """Check the on-disk files against the supplied public key or current signer before any private transfer."""
    from cryptography.hazmat.primitives.asymmetric.ed25519 import Ed25519PublicKey
    if key is None:
        from signing import public_hex, private_key
        key = public_hex(private_key())
    verifier = Ed25519PublicKey.from_public_bytes(bytes.fromhex(key))
    entries = json.loads((output / "index.json").read_text(encoding="utf8"))
    cities = ("isfahan", "shiraz", "tabriz", "mashhad")
    expected = FILES | {"map/boundaries.bin", "map/tehran.bin", DATASET} | {
        f"map/{city}{suffix}.bin" for city in cities for suffix in ("", "_borders")
    }
    if set(entries) != expected:
        raise ValueError("Incomplete package set")
    for name, item in entries.items():
        header = item["header"].encode("ascii")
        if name == DATASET:
            payload = (output / (DATASET + ".gz")).read_bytes()
            signature = bytes.fromhex(item["signature"])
            digest = item["header"].split("|")[3]
        else:
            path = output / (name.replace("/", "@") + ".mma")
            with path.open("rb") as stream:
                if stream.read(4) != struct.pack(">I", len(header)) or stream.read(len(header)) != header:
                    raise ValueError("Header mismatch")
                signature = stream.read(64)
                payload = stream.read(MAX_BYTES + 1)
            fields = item["header"].split("|")
            if message(name, *map(int, fields[2:5]), payload) != item["header"]:
                raise ValueError("Metadata mismatch")
            digest = fields[-1]
        verifier.verify(signature, header)
        if sha(payload) != digest:
            raise ValueError("Payload mismatch")
    return len(entries)


def export(cur, revision, version, minimum, output):
    network, assets = verified_assets(cur, revision, include_network=True)
    bundle = mobile(network, {name: json.loads(assets["network/" + name]) for name in FIELDS})
    files = {key.removeprefix("asset/"): value for key, value in assets.items() if key.startswith("asset/")}
    if not FILES <= files.keys():
        raise ValueError("Incomplete revision")
    entries = {}
    for name, payload in files.items():
        header = message(name, network, version, minimum, payload)
        entries[name] = dict(header=header, file=name.replace("/", "@") + ".mma")
    if output:
        if not KEY_FILE.is_file():
            raise ValueError("Existing signing key required")
        output.mkdir(parents=True, exist_ok=False)
        for name, item in entries.items():
            text = item["header"]
            header = text.encode("ascii")
            with (output / item["file"]).open("xb") as stream:
                stream.write(struct.pack(">I", len(header)))
                stream.write(header)
                stream.write(bytes.fromhex(sign(text)))
                stream.write(files[name])
        header = network_message(DATASET, network, sha(bundle), minimum)
        entries[DATASET] = dict(header=header, signature=sign(header), file=DATASET + ".gz")
        (output / (DATASET + ".gz")).write_bytes(bundle)
        (output / "index.json").write_text(json.dumps(entries, indent=2), encoding="utf8")
        verify_output(output)
    print(json.dumps(dict(network=network, assets=len(files), gzip=sha(bundle), version=version, signed=bool(output))))


if __name__ == "__main__":
    from online_db import connect
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--revision", required=True)
    parser.add_argument("--version", type=int, required=True)
    parser.add_argument("--min-app", type=int, required=True)
    parser.add_argument("--output", type=Path, help="New private directory. Omit for read-only preview.")
    args = parser.parse_args()
    with connect() as conn, conn.cursor() as cur:
        cur.execute("set transaction isolation level repeatable read, read only")
        export(cur, args.revision, args.version, args.min_app, args.output)

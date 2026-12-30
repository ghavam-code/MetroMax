"""Make disposable independently signed generations without reading any private signing key."""
import gzip
import json
from pathlib import Path
import struct
import sys
from cryptography.hazmat.primitives import serialization
from cryptography.hazmat.primitives.asymmetric.ed25519 import Ed25519PrivateKey

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "publish"))
from asset_packages import DATASET, message, network_message, sha
from offline_files import android_key, verified_set


def generate(source, root):
    rows = verified_set(source, android_key())
    private = Ed25519PrivateKey.generate()
    public = private.public_key().public_bytes(serialization.Encoding.Raw, serialization.PublicFormat.Raw).hex()
    root.mkdir(parents=True, exist_ok=False)
    snapshot = json.loads(gzip.decompress((source / (DATASET + ".gz")).read_bytes()))
    meta, = [r for r in snapshot["meta"]["rows"] if r[0] == "data_version"]
    for version in (1001, 1002):
        folder = root / str(version)
        folder.mkdir()
        meta[1] = str(version)
        data = gzip.compress(json.dumps(snapshot, ensure_ascii=False, separators=(",", ":")).encode(), mtime=0)
        header = network_message(DATASET, version, sha(data), 1)
        index = {DATASET: dict(header=header, signature=private.sign(header.encode()).hex())}
        (folder / (DATASET + ".gz")).write_bytes(data)
        for _, name, package in rows:
            length, = struct.unpack(">I", package[:4])
            payload = package[4 + length + 64:]
            if name == "guide/stories.json":
                stories = json.loads(payload)
                stories["source"]["title"] = f"QA-{version}"
                payload = json.dumps(stories, ensure_ascii=False).encode()
            header = message(name, version, version, 1, payload)
            signature = private.sign(header.encode())
            index[name] = dict(header=header, signature=signature.hex())
            (folder / (name.replace("/", "@") + ".mma")).write_bytes(
                struct.pack(">I", len(header)) + header.encode() + signature + payload)
        (folder / "index.json").write_text(json.dumps(index), encoding="utf8")
        verified_set(folder, public)
    (root / "public.hex").write_text(public, encoding="ascii")


if __name__ == "__main__":
    generate(Path(sys.argv[1]), Path(sys.argv[2]))

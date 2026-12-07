"""The Ed25519 key that signs reference-data bundles and subscriptions (docs/DATABASE_DESIGN.md §2, §10). The private
half lives only in the owner's git-ignored signing-key.txt and, for the subscription signatures, in the server's Vault;
the public half is built into the app (security/Signatures.kt), which refuses anything not signed with it.

    python tools/publish/signing.py               # makes the key if there is none; prints the public key
    python tools/publish/with_password.py signing.py --install   # also puts the private key into the server's Vault

Messages are prefixed by what they are, so a signature for one purpose is never valid for the other.
"""
import sys
from pathlib import Path

from cryptography.hazmat.primitives import serialization
from cryptography.hazmat.primitives.asymmetric.ed25519 import Ed25519PrivateKey

REPO = Path(__file__).resolve().parents[2]
KEY_FILE = REPO / "signing-key.txt"
VAULT_NAME = "metromax_signing_key"


def private_key() -> Ed25519PrivateKey:
    if not KEY_FILE.exists():
        seed = Ed25519PrivateKey.generate().private_bytes(serialization.Encoding.Raw, serialization.PrivateFormat.Raw,
                                                         serialization.NoEncryption())
        KEY_FILE.write_text("# MetroMax Ed25519 signing seed (hex). Never share or commit.\n" + seed.hex() + "\n", encoding="utf-8")
    seed = bytes.fromhex([line for line in KEY_FILE.read_text(encoding="utf-8").splitlines() if line and not line.startswith("#")][0])
    return Ed25519PrivateKey.from_private_bytes(seed)


def public_hex(key: Ed25519PrivateKey) -> str:
    return key.public_key().public_bytes(serialization.Encoding.Raw, serialization.PublicFormat.Raw).hex()


def sodium_secret_hex(key: Ed25519PrivateKey) -> str:
    """libsodium's 64-byte secret key (seed then public key), as pgsodium.crypto_sign_detached takes it."""
    seed = key.private_bytes(serialization.Encoding.Raw, serialization.PrivateFormat.Raw, serialization.NoEncryption())
    return seed.hex() + public_hex(key)


def sign(message: str) -> str:
    return private_key().sign(message.encode("utf-8")).hex()


def main() -> None:
    key = private_key()
    print("public key:", public_hex(key))
    if "--install" in sys.argv:
        from online_db import connect
        with connect() as conn, conn.cursor() as cur:
            cur.execute("select id from vault.secrets where name = %s", (VAULT_NAME,))
            row = cur.fetchone()
            if row:
                cur.execute("select vault.update_secret(%s, %s)", (row[0], sodium_secret_hex(key)))
            else:
                cur.execute("select vault.create_secret(%s, %s, %s)", (sodium_secret_hex(key), VAULT_NAME, "Ed25519 key of MetroMax signatures"))
            conn.commit()
        print("installed in the server's Vault as", VAULT_NAME)


if __name__ == "__main__":
    main()

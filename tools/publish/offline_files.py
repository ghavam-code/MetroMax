"""Validate private exports locally. No connection or publication from the command line."""
import argparse
import json
import re
from pathlib import Path

from asset_packages import DATASET, verify_output


def android_key():
    source = Path(__file__).resolve().parents[2] / "android/app/src/main/java/ir/metromax/security/Signatures.kt"
    return re.search(r'PUBLIC_KEY\s*=\s*"([0-9a-f]{64})"', source.read_text(encoding="utf-8"))[1]


def verified_set(folder, public_key):
    verify_output(folder, public_key)
    index = json.loads((folder / "index.json").read_text(encoding="utf-8"))
    prefix, dataset, version, _, minimum = index.pop(DATASET)["header"].split("|")
    if prefix != "metromax-bundle-v1" or dataset != DATASET:
        raise ValueError("Invalid network descriptor")
    rows = []
    for name, metadata in index.items():
        fields = metadata["header"].split("|")
        if fields[2] != version or int(fields[4]) > int(minimum):
            raise ValueError("Incompatible supplement")
        rows.append((int(version), name, (folder / (name.replace("/", "@") + ".mma")).read_bytes()))
    return rows


def provision(cur, folder):
    """For an authorized release transaction only. Never replace a set for an existing version."""
    rows = verified_set(folder, android_key())
    cur.executemany("insert into mm_reference.offline_file(network,name,package) values(%s,%s,%s)", rows)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("folder", type=Path)
    rows = verified_set(parser.parse_args().folder, android_key())
    print("verified network", rows[0][0], "supplements", len(rows))

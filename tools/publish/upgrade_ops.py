"""Upgrade private tables, check against the shipped network and stage a private revision only."""
import argparse
import json
from pathlib import Path

from catalog_archive import checksum, inventory
from import_ops import apply_schema_safe, csv_rows, connect_live
from ops_snapshot import snapshot
from ops_sync import TABLES, fingerprint
from reference_catalog import ASSETS, canonical_text, FIELDS, encode, mobile, network, verified_assets, revision, sha, stage


def verified(folder):
    receipt = json.loads((folder / "verified.json").read_text(encoding="utf8"))
    manifest = json.loads((folder / "archive.json").read_text(encoding="utf8"))
    if (manifest.get("extra_float_digits") != 3 or receipt["manifest"] != checksum(folder / "archive.json")
            or manifest["sha256"] != checksum(folder / "catalog.dump")
            or not all(any(t.startswith(s + ".") for t in manifest["tables"])
                       for s in ("public", "mm_ops", "mm_reference", "metromax_private"))):
        raise ValueError("Verified full archive required")
    if manifest.get("dependencies") != checksum(folder / "dependencies.json"):
        raise ValueError("Invalid archive dependencies")
    return manifest


def seed_headers(cur, version):
    """Populate only previously missing metadata from a verified private revision of the same network."""
    cur.execute("select digest from mm_reference.revision where data_version=%s order by created_at desc limit 1",
                (version,))
    row = cur.fetchone()
    if not row:
        raise ValueError("No compatible private source")
    _, assets = verified_assets(cur, row[0], include_maps=False)
    for key, omitted in (("attractions", {"places", "facilities", "brtLogical"}), ("stories", {"stories"})):
        doc = json.loads(assets[f"asset/guide/{key}.json"])
        header = {k: v for k, v in doc.items() if k not in omitted}
        cur.execute("insert into mm_ops.guide_header values (%s,%s) on conflict do nothing",
                    (key, json.dumps(header)))
    from asset_order import ordering
    order = ordering(json.loads(assets["asset/guide/attractions.json"]),
                     json.loads(assets["asset/guide/stories.json"]),
                     csv_rows(assets["asset/database/brt_transfers.csv"]))
    cur.execute("insert into mm_ops.guide_header values ('asset_order',%s) on conflict do nothing",
                (json.dumps(order),))
    for alias in csv_rows(assets["asset/station_search_aliases.csv"]):
        cur.execute("update mm_ops.search_alias set note=%s where station_id=%s and alias=%s and note is null",
                    (alias.get("note"), int(alias["id"]), alias["alias"]))


def compare_assets(parts):
    """Distinguish identical bytes, ordering/format differences and genuinely different records."""
    paths = [*ASSETS.glob("map/*.bin"), *ASSETS.glob("database/brt_*.csv"),
             ASSETS / "station_search_aliases.csv", ASSETS / "guide/stories.json",
             ASSETS / "guide/attractions.json"]
    result = {}
    for path in paths:
        name = path.relative_to(ASSETS).as_posix()
        before = path.read_bytes()
        after = parts["asset/" + name]
        if before == after:
            result[name] = "exact"
            continue
        def normalized(data, unordered):
            if name.endswith(".bin"):
                return data
            if name.endswith(".csv"):
                doc = {"rows": csv_rows(canonical_text(data))}
                if name == "database/brt_transfers.csv":
                    from decimal import Decimal
                    for row in doc["rows"]:
                        value = Decimal(row["walk_m"])
                        if not value.is_finite() or value <= 0:
                            raise ValueError("Invalid walking distance")
                        row["walk_m"] = format(value.normalize(), "f")
            else:
                doc = json.loads(data)
            if unordered:
                for key in ("places", "facilities", "stories", "rows"):
                    if key in doc:
                        doc[key].sort(key=lambda row: json.dumps(row, sort_keys=True))
            return json.dumps(doc, sort_keys=True)
        if normalized(before, False) == normalized(after, False):
            result[name] = "format"
        elif normalized(before, True) == normalized(after, True):
            result[name] = "order"
        else:
            result[name] = "different"
    return result


def check(cur):
    version, local = network()
    remote_version, parts, stats = snapshot(cur)
    mismatches = [k for k in FIELDS if encode(local[k]) != parts["network/" + k]]
    if version != remote_version or mismatches or sha(mobile(version, local)) != stats["gzip"]:
        raise ValueError(f"Network comparison failed: {mismatches}")
    stats["assets"] = compare_assets(parts)
    if set(stats["assets"].values()) - {"format", "exact"}:
        raise ValueError("Supplement mismatch: " + str(stats["assets"]))
    return version, parts, stats


def upgrade(cur, expected=None):
    """All DDL, initial audit state and revision inserts share a rollback boundary."""
    cur.execute("set local lock_timeout='5s'")
    apply_schema_safe(cur)
    cur.execute("lock table " + ", ".join("mm_ops." + table for table in TABLES)
                + " in share row exclusive mode")
    cur.execute("select value from mm_ops.meta where key='data_version'")
    seed_headers(cur, int(cur.fetchone()[0]))
    version, parts, stats = check(cur)
    digest = revision(version, parts)
    state = fingerprint(cur)
    token = sha(encode([digest, state]))
    if expected is not None:
        if expected != token:
            raise ValueError("Changed operational state")
        stage(cur, version, parts)
        cur.execute("select changes->>'after' from mm_ops.sync_history order by id desc limit 1")
        prior = cur.fetchone()
        if prior and prior[0] != state:
            raise ValueError("Unreviewed operational edits")
        if not prior:
            cur.execute("insert into mm_ops.sync_history(revision,parent,changes) values (%s,%s,%s)",
                        (digest, state, json.dumps(dict(after=state, migration="binary64"))))
    return dict(stats, version=version, revision=digest, plan=token, staged=expected is not None)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--archive", type=Path, required=True)
    parser.add_argument("--apply", metavar="PREVIEW_DIGEST")
    args = parser.parse_args()
    manifest = verified(args.archive)
    with connect_live() as conn, conn.cursor() as cur:
        cur.execute("set transaction isolation level repeatable read")
        if manifest["version"] != conn.info.server_version:
            raise ValueError("Server version mismatch")
        private = {k: v for k, v in manifest["tables"].items() if k.startswith(("mm_ops.", "mm_reference."))}
        if inventory(conn, ["mm_ops", "mm_reference"]) != private:
            raise ValueError("Private state changed since backup")
        result = upgrade(cur, args.apply)
        if not args.apply:
            conn.rollback()
    print(json.dumps(result))

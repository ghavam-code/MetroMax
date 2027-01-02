"""Rehearse one reviewed serving-cell replacement on a restored catalog before publication."""
import argparse
import gzip
import hashlib
import json
import struct
from pathlib import Path

import catalog_archive
from asset_packages import DATASET, export
from offline_deploy import compare_ops, require
from offline_files import android_key, verified_set
from ops_snapshot import snapshot
from ops_sync import fingerprint
from reference_catalog import encode, sha, stage
from upgrade_ops import verified


def fingerprint_cells(rows):
    """Same ordered rows and binary64 probabilities as ReferenceGeneration on Android."""
    digest = hashlib.sha256()
    for row in sorted(rows, key=lambda r: r[:5]):
        values = list(row)
        values[5] = struct.unpack(">q", struct.pack(">d", values[5]))[0]
        text = "|".join("null" if v is None else str(v) for v in values)
        digest.update((text + "\n").encode())
    return digest.hexdigest()


def distribution(evidence):
    """Keep sample counts, without inferring directions or inventing neighbor evidence."""
    total = sum(row[1] for row in evidence)
    require(len({row[0] for row in evidence}) == len(evidence), "Duplicate station")
    require(all(type(n) is int and n > 0 and type(s) is int and 0 < s < 5001
                for s, n, line, route in evidence), "Invalid evidence")
    return sorted([[s, n / total, n, line, route] for s, n, line, route in evidence])


def replace(cur, key, before, after):
    """Only explicit omissions from the reviewed cell can remove a mapping."""
    where = "mcc=%s and mnc=%s and rat=%s and cid=%s"
    query = "select station_id,p,samples,line_id,route_id from mm_ops.cell_station where " + where
    def read():
        return [list(row) for row in cur.execute(query + " order by station_id for update", key)]
    require(len(key) == 4 and read() == before and before != after, "Stale or unchanged cell")
    for station, p, count, line, route in after:
        require(cur.execute("""select 1 from mm_ops.route_stop s join mm_ops.route r on s.route_id=r.id
                join mm_ops.station t on t.id=s.station_id where t.active=1 and s.station_id=%s
                and r.line_id=%s and (%s::text is null or r.id=%s) limit 1""",
                            (station, line, route, route)).fetchone(), "Invalid platform or direction")
        cur.execute("""insert into mm_ops.cell_station(mcc,mnc,rat,cid,station_id,p,samples,line_id,route_id)
                       values (%s,%s,%s,%s,%s,%s,%s,%s,%s)
                       on conflict(mcc,mnc,rat,cid,station_id) do update set p=excluded.p,
                       samples=excluded.samples,line_id=excluded.line_id,route_id=excluded.route_id""",
                    (*key, station, p, count, line, route))
    for station in {r[0] for r in before} - {r[0] for r in after}:
        cur.execute("delete from mm_ops.cell_station where " + where + " and station_id=%s", (*key, station))
    require(read() == after, "Cell readback failed")


def run(db, args):
    """Build from mm_ops, never from a development asset. Local execution is rolled back."""
    plan = json.loads(args.plan.read_text(encoding="utf-8"))
    key, before, version = plan["key"], plan["before"], plan["version"]
    after = distribution(plan["evidence"])
    folder = args.output
    cur = db.cursor()
    cur.execute("set transaction isolation level repeatable read")
    cur.execute("set local lock_timeout='5s'")
    cur.execute("set local extra_float_digits=3")
    if args.apply_reviewed:
        manifest = verified(args.archive)
        private = {k: v for k, v in manifest["tables"].items() if k.startswith(("mm_ops.", "mm_reference."))}
        require(db.info.server_version == manifest["version"] and
                catalog_archive.inventory(db, ["mm_ops", "mm_reference"]) == private, "Archive no longer current")
    cur.execute("lock table mm_ops.cell_station,mm_ops.meta in share row exclusive mode")
    old, minimum = cur.execute("""select version,min_app_version from public.data_version
                                where dataset='network' for update""").fetchone()
    print("current", old, "min", minimum, "next", version, flush=True)
    require(type(version) is int and old < version <= 2147483647, "Version must increase")
    require(cur.execute("select value from mm_ops.meta where key='data_version'").fetchone() == (str(old),),
            "Private and published networks differ")
    latest = cur.execute("""select version,min_app_version,data from public.reference_bundle
                            where dataset=%s order by version desc limit 1""", (DATASET,)).fetchone()
    require(latest[:2] == (old, minimum), "Unexpected published bundle")
    previous = json.loads(gzip.decompress(latest[2]))
    parent = fingerprint(cur)
    require(cur.execute("select changes->>'after' from mm_ops.sync_history order by id desc limit 1")
            .fetchone() == (parent,), "Unreviewed operational edits")
    replace(cur, key, before, after)
    cur.execute("update mm_ops.meta set value=%s where key='data_version'", (str(version),))
    actual, parts, _ = snapshot(cur)
    require(actual == version, "Snapshot version")
    require(set(previous) == {k[8:] for k in parts if k.startswith("network/")}, "Table set changed")
    old_files = dict(cur.execute("select name, package from mm_reference.offline_file where network=%s", (old,)))
    require(len(old_files) == 16, "Previous assets incomplete")
    for name, data in old_files.items():
        offset = 4 + int.from_bytes(data[:4], "big") + 64
        require(data[offset:] == parts["asset/" + name], "Asset content changed: " + name)
    for name, table in previous.items():
        current = json.loads(parts["network/" + name])
        require(current["columns"] == table["columns"], "Schema change needs a compatible app")
        def unaffected(rows):
            return [r for r in rows if not (name == "meta" and r[0] == "data_version")
                    and not (name == "cell_station" and r[:4] == key)]
        require(unaffected(current["rows"]) == unaffected(table["rows"]), "Unexpected diff: " + name)
    digest = stage(cur, version, parts, bootstrap=False)
    if not args.apply_reviewed:
        export(cur, digest, version, minimum, folder)
    rows = verified_set(folder, android_key())
    require(len(rows) == 16, "Supplement count")
    compare_ops(cur, folder)
    payload = (folder / (DATASET + ".gz")).read_bytes()
    item = json.loads((folder / "index.json").read_text())[DATASET]
    require(int(item["header"].split("|")[-1]) == minimum, "Minimum build changed")
    table = json.loads(gzip.decompress(payload))["cell_station"]
    print("cells", fingerprint_cells(previous["cell_station"]["rows"]), "->", fingerprint_cells(table["rows"]))
    require([r[4:] for r in table["rows"] if r[:4] == key] == after, "Signed cell mismatch")
    review = sha(encode([catalog_archive.checksum(args.archive / "archive.json"), parent, plan,
                         digest, sha(payload), [sha(r[2]) for r in rows]]))
    require(not args.apply_reviewed or args.apply_reviewed == review, "Review expired")
    cur.executemany("insert into mm_reference.offline_file(network,name,package) values(%s,%s,%s)", rows)
    cur.execute("""insert into public.reference_bundle(dataset,version,data,checksum_sha256,signature,min_app_version)
                   values (%s,%s,%s,%s,%s,%s)""", (DATASET, version, payload, sha(payload), item["signature"], minimum))
    history = dict(after=fingerprint(cur), cell=key, previous_rows=before, new_rows=after)
    cur.execute("insert into mm_ops.sync_history(revision,parent,changes) values (%s,%s,%s)",
                (review, parent, json.dumps(history)))
    cur.execute("""update public.data_version set version=%s,checksum_sha256=%s,size_bytes=%s,updated_at=now()
                   where dataset='network' and version=%s""", (version, sha(payload), len(payload), old))
    require(cur.rowcount == 1, "Pointer conflict")
    for build, have, expected in [(minimum, old, version), (184, version, None), (184, old, version)]:
        answer = cur.execute("select public.reference_bundle_newer(%s,%s,%s)->>'version'",
                             (DATASET, have, build)).fetchone()[0]
        require(answer == (str(expected) if expected else None), "Unexpected version selection")
    if args.apply_reviewed is None:
        # Exercise removal on the disposable restore only, without modifying signed output.
        cur.execute("savepoint removal")
        replace(cur, key, after, [])
        _, removed, _ = snapshot(cur)
        require(not any(r[:4] == key for r in json.loads(removed["network/cell_station"])["rows"]),
                "Removed mapping still exported")
        cur.execute("rollback to removal")
    print("review", review, "rows", after)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__, allow_abbrev=False)
    for name in ("archive", "plan", "output"):
        parser.add_argument(name, type=Path)
    parser.add_argument("--bin", type=Path, required=True)
    parser.add_argument("--apply-reviewed")
    args = parser.parse_args()
    catalog_archive.BIN = args.bin.resolve(strict=True)
    if args.apply_reviewed is None:
        catalog_archive.verify(args.archive, local_check=lambda db: run(db, args))
    else:
        require(len(args.apply_reviewed) == 64, "Missing approval digest")
        from online_db import connect
        with connect() as db:
            run(db, args)
        print("Committed")

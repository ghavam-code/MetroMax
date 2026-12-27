"""Transactional Excel-only edits on an already migrated private catalog."""
import json
import sys

from import_ops import ROOT, csv_rows, load_transfers
from ops_snapshot import snapshot
from ops_sync import TABLES, diff, fingerprint, reconcile
from reference_catalog import encode, sha, stage

sys.path.insert(0, str(ROOT / "tools"))
from brt_transfer_import import apply_items, read_excel, validate

KEY = ["metro_id", "platform_id", "line_id", "direction"]


def validate_review(cur, items):
    """Use the operational network for distance, city and directional membership checks."""
    cur.execute("select platform_id,logical_id from mm_ops.brt_platform")
    platforms = {sid: dict(logical_id=logical) for sid, logical in cur}
    cur.execute("select id,lat,lon from mm_ops.station where lat is not null and lon is not null")
    coords = {sid: (lat, lon) for sid, lat, lon in cur}
    cur.execute("""select r.id,l.id,l.ref,t.station_id,l.network from mm_ops.route r
                   join mm_ops.line l on l.id=r.line_id join mm_ops.route_stop t on t.route_id=r.id""")
    cities, patterns, members, metro = {}, {}, set(), set()
    for rid, lid, ref, sid, city in cur:
        cities[sid] = city
        if lid.startswith(("tehran-", "karaj-")):
            metro.add(sid)
        if lid.startswith("brt-"):
            direction = rid.rsplit(":", 1)[-1]
            patterns[lid, direction] = dict(line_id=lid, number=ref.removeprefix("BRT"))
            members.add((sid, lid, direction))
    validate(items, platforms, patterns, metro, members, coords, cities)
    if len({tuple(row[k] for k in KEY) for row in items}) != len(items):
        raise ValueError("Duplicate normalized transfer key")


def review(cur, path, approval=None):
    """Only explicit opinions alter a direction. The exact plan also binds notes and rejected rows."""
    items = read_excel(path)
    for table in TABLES:
        cur.execute(f"lock table mm_ops.{table} in share row exclusive mode")
    validate_review(cur, items)
    decisions = [r for r in items if r["enter"] != "skip" or r["exit"] != "skip"]
    version, parts, _ = snapshot(cur)
    current = csv_rows(parts["asset/database/brt_transfers.csv"])
    proposed, log = apply_items(current, decisions)
    if not decisions:
        return dict(decisions=0, active=len(current), applied=False)
    cur.execute("create temp table transfer (like mm_ops.transfer including indexes) on commit drop")
    load_transfers(cur, proposed)
    keys = {"transfer": KEY}
    changes, parent = diff(cur, keys)
    token = sha(encode([parent, decisions, proposed]))
    result = dict(plan=token, decisions=len(decisions), active=len(current), proposed=len(proposed),
                  changes=changes, log=log, applied=False)
    if not approval:
        return result
    if approval != token or changes["transfer"]["disabled"] > 1:
        raise ValueError("Stale plan or bulk deactivation")
    cur.execute("select changes->>'after',changes->'decisions' from mm_ops.sync_history order by id desc limit 1")
    last = cur.fetchone()
    if last and last[0] != parent:
        raise ValueError("Operational edits detected")
    if last and last[1] == decisions and proposed == current:
        return result
    reconcile(cur, keys, changes)
    updated_version, updated, _ = snapshot(cur)
    active = csv_rows(updated["asset/database/brt_transfers.csv"])
    if updated_version != version or len(active) != len(proposed):
        raise ValueError("Unexpected snapshot after review")
    digest = stage(cur, version, updated)
    history = dict(after=fingerprint(cur), decisions=decisions, previous_transfers=current, revision=digest)
    cur.execute("insert into mm_ops.sync_history(revision,parent,changes) values (%s,%s,%s)",
                (token, parent, json.dumps(history)))
    result["applied"] = True
    return result

"""Full catalog reconciliation. Staging never infers deletions from partial imports."""
import json

from import_ops import apply_schema_safe, load_rows, snapshot_network
from reference_catalog import FIELDS, encode, mobile, revision, sha, stage

# Parent tables precede their children. Unlisted administrative tables are never synced.
TABLES = (*FIELDS, "city", "brt_platform", "brt_legacy", "search_alias", "poi_source",
          "guide_header", "guide_place", "facility", "story", "bus_stop", "bus_route", "bus_stop_route",
          "source_map", "brt_pattern", "interchange_review", "map_asset", "transfer")


def prepare(cur, parts):
    """Reuse the loader with isolated empty tables, preserving unique constraints."""
    keys = {}
    for table in TABLES:
        cur.execute(f"lock table mm_ops.{table} in share row exclusive mode")
        cur.execute(f"create temp table {table} (like mm_ops.{table} including indexes) on commit drop")
        cur.execute("select a.attname from pg_index i cross join lateral "
                    "unnest(i.indkey) with ordinality k(num,pos) join pg_attribute a "
                    "on a.attrelid=i.indrelid and a.attnum=k.num "
                    "where i.indrelid=%s::regclass and i.indisprimary order by k.pos",
                    ("mm_ops." + table,))
        keys[table] = [r[0] for r in cur]
        if not keys[table]:
            raise ValueError(table)
    from import_ops import csv_rows
    transfers = csv_rows(parts["asset/database/brt_transfers.csv"])
    if transfers != json.loads(parts["source/transfers"]):
        raise ValueError("Transfer sources disagree")
    if not transfers or any(r["valid"] != "1" or (r["enter"], r["exit"]) not in
                            {("1", "1"), ("1", "0"), ("0", "1")} for r in transfers):
        raise ValueError("Incomplete or inactive transfer source")
    load_rows(cur, parts)
    cur.execute("select count(*) from pg_temp.transfer")
    if cur.fetchone()[0] != len(transfers):
        raise ValueError("Duplicate transfer key")
    cur.execute("""select 1 from pg_temp.transfer t
        left join pg_temp.brt_platform b on b.platform_id=t.platform_id
        left join pg_temp.route_stop r on r.station_id=t.platform_id and r.route_id=t.line_id||':'||t.direction
        where b.platform_id is null or r.station_id is null or t.walk_m <= 0 or t.walk_s <= 0 limit 1""")
    if cur.fetchone():
        raise ValueError("Invalid transfer membership or walk")
    return keys


def diff(cur, keys):
    """Bind the plan to current content, including changed values with unchanged counts."""
    changes = {}
    for table, pk in keys.items():
        key = pk[0]
        cur.execute(f"""select
            count(*) filter(where a.{key} is null),
            count(*) filter(where b.{key} is null),
            count(*) filter(where a.{key} is not null and b.{key} is not null and a.* is distinct from b.*),
            count(*) filter(where a.* is not distinct from b.*)
            from mm_ops.{table} a full join pg_temp.{table} b using ({','.join(pk)})""")
        added, removed, updated, same = cur.fetchone()
        disabled = 0
        if table == "transfer":
            cur.execute("""select count(*) from mm_ops.transfer a left join pg_temp.transfer b
                           using (metro_id,platform_id,line_id,direction)
                           where a.valid=1 and b.metro_id is null""")
            disabled = cur.fetchone()[0]
            removed = 0
        if not added + updated + same:
            raise ValueError(f"Empty source: {table}")
        changes[table] = dict(added=added, removed=removed, disabled=disabled, updated=updated, unchanged=same)
    return changes, fingerprint(cur)


def fingerprint(cur):
    """A content fingerprint covers every managed table, excluding the audit trail itself."""
    cur.execute("set local extra_float_digits=3")
    before = {}
    for table in TABLES:
        cur.execute(f"""select encode(sha256(coalesce(string_agg(digest, ''::bytea order by digest),
                         ''::bytea)), 'hex') from
                         (select sha256(convert_to(row_to_json(t)::text,'UTF8')) digest from mm_ops.{table} t) digests""")
        before[table] = cur.fetchone()[0]
    return sha(encode(before))


def reconcile(cur, keys, changes):
    """Archive displaced rows before a reviewed removal. FK violations abort the transaction."""
    if changes["transfer"]["disabled"]:
        cur.execute("""update mm_ops.transfer a set valid=0 where a.valid=1 and not exists
                    (select from pg_temp.transfer b where (a.metro_id,a.platform_id,a.line_id,a.direction)
                    = (b.metro_id,b.platform_id,b.line_id,b.direction))""")
    for table in keys:
        if not changes[table]["added"] + changes[table]["updated"]:
            continue
        cur.execute(f"select * from pg_temp.{table} limit 0")
        fields = [d.name for d in cur.description if d.name not in keys[table]]
        updates = ",".join(f"{c}=excluded.{c}" for c in fields)
        action = f"update set {updates} where a.* is distinct from excluded.*" if fields else "nothing"
        cur.execute(f"insert into mm_ops.{table} as a select * from pg_temp.{table} "
                    f"on conflict ({','.join(keys[table])}) do {action}")


def synchronize(cur, version, parts, approval=None, disable=(), *, bootstrap=True):
    """Apply only the exact reviewed plan, with optimistic version and content checks."""
    if bootstrap:
        apply_schema_safe(cur)
    keys = prepare(cur, parts)
    changes, parent = diff(cur, keys)
    digest = revision(version, parts)
    token = sha(encode([parent, digest, changes]))
    cur.execute("""select a.metro_id,a.platform_id,a.line_id,a.direction from mm_ops.transfer a
                   left join pg_temp.transfer b using (metro_id,platform_id,line_id,direction)
                   where a.valid=1 and b.metro_id is null order by 1,2,3,4""")
    missing = [":".join(map(str, row)) for row in cur]
    result = dict(plan=token, changes=changes, disable=missing, applied=False)
    if not approval:
        return result
    if sorted(disable) != missing:
        raise ValueError("Missing or unexpected explicit transfer rejection")
    if approval != token:
        raise ValueError("Stale plan")
    cur.execute("select value from mm_ops.meta where key='data_version'")
    current = cur.fetchone()
    if current and int(current[0]) > version:
        raise ValueError("Older network version")
    if any(c["removed"] for t, c in changes.items() if t != "transfer"):
        raise ValueError("Non-transfer removals require a separate reviewed migration")
    if changes["transfer"]["disabled"] > 1:
        raise ValueError("Bulk removal refused")
    cur.execute("select changes->>'after' from mm_ops.sync_history order by id desc limit 1")
    last = cur.fetchone()
    if last and last[0] != parent:
        raise ValueError("Operational edits detected. Export and review before reimport.")
    if not any(c["added"] + c["updated"] + c["disabled"] + c["removed"] for c in changes.values()):
        return result
    if current and int(current[0]) == version and any(
            changes[t]["added"] + changes[t]["updated"] for t in FIELDS):
        raise ValueError("Changed network needs a newer version")
    cur.execute("select coalesce(jsonb_agg(t), '[]') from mm_ops.transfer t")
    history = dict(changes=changes, previous_transfers=cur.fetchone()[0])
    reconcile(cur, keys, changes)
    tables = snapshot_network(cur)
    mobile(version, tables)
    for name in FIELDS:
        if encode(tables[name]) != parts["network/" + name]:
            raise ValueError(f"Typed snapshot mismatch: {name}")
    history["after"] = fingerprint(cur)
    stage(cur, version, parts, bootstrap=bootstrap)
    cur.execute("insert into mm_ops.sync_history(revision,parent,changes) values (%s,%s,%s)",
                (token, parent, json.dumps(history)))
    result["applied"] = True
    return result

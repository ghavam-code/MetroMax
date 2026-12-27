"""Read-only extract and audit of the 2024 Poi table.

  python tools/poi_extract.py [--db PATH] [--out DIR]

The source file is opened with SQLite URI mode=ro&immutable=1 and is never written.
Only table Poi is used. Old Bus/Subway tables are ignored on purpose: they must not
replace the current BRT/metro network.
"""
from __future__ import annotations

import argparse
import csv
import hashlib
import re
import sqlite3
from collections import Counter, defaultdict
from pathlib import Path

REPO = Path(__file__).resolve().parents[1]
DEFAULT_DB = REPO / "data/BRT_and_BUS_Tehran/old_database_2024"
DEFAULT_OUT = REPO / "work/poi-brt-final-qa/01-poi"

# Greater Tehran, Karaj edge, Parand and IKA. Used only to flag, never to invent a coordinate.
TEHRAN_LAT = (35.15, 35.95)
TEHRAN_LON = (50.85, 51.75)

_DIGITS = str.maketrans("۰۱۲۳۴۵۶۷۸۹٠١٢٣٤٥٦٧٨٩", "01234567890123456789")
_ARABIC = str.maketrans({
    "ي": "ی",
    "ك": "ک",
    "ة": "ه",
    "أ": "ا",
    "إ": "ا",
    "آ": "ا",
    "ؤ": "و",
    "ئ": "ی",
})
_SPACE = re.compile(r"[\s\u200c\u200d\u00a0]+")
_PUNCT = re.compile(r"[()\[\]{}«»\"'،,.\-–—_/\\]+")


def open_poi(path: Path) -> sqlite3.Connection:
    """Open [path] read-only so SQLite cannot create WAL/SHM beside the owner's file."""
    uri = "file:" + path.resolve().as_posix() + "?mode=ro&immutable=1"
    conn = sqlite3.connect(uri, uri=True)
    conn.row_factory = sqlite3.Row
    return conn


def display_name(name: str | None) -> str:
    """Trim and collapse whitespace; keep the source spelling otherwise."""
    text = (name or "").replace("\u00a0", " ").strip()
    return _SPACE.sub(" ", text).strip()


def normalize_name(name: str | None) -> str:
    """Repeatable search key: Persian letters, Latin digits, no spaces or punctuation."""
    text = display_name(name).translate(_DIGITS).translate(_ARABIC).lower()
    text = re.sub(r"\(.*?\)", "", text)
    text = _PUNCT.sub("", text)
    text = _SPACE.sub("", text)
    return text


def coord_key(lat, lon) -> str:
    if lat is None or lon is None:
        return ""
    return f"{float(lat):.8f},{float(lon):.8f}"


def flags_for(row: dict, name_counts: Counter, coord_groups: dict) -> list[str]:
    flags: list[str] = []
    raw = row["name"] or ""
    name = display_name(raw)
    lat, lon = row["latitude"], row["longitude"]
    if raw != name:
        flags.append("extra_space")
    if "\u200c" in raw:
        flags.append("zwnj")
    if any(ch in raw for ch in "يكةأإ"):
        flags.append("arabic_letters")
    if any(ch in raw for ch in "۰۱۲۳۴۵۶۷۸۹٠١٢٣٤٥٦٧٨٩"):
        flags.append("non_latin_digits")
    if not name:
        flags.append("empty_name")
    if lat is None or lon is None:
        flags.append("empty_coord")
        return flags
    try:
        lat_f, lon_f = float(lat), float(lon)
    except (TypeError, ValueError):
        flags.append("invalid_coord")
        return flags
    if not (-90 <= lat_f <= 90 and -180 <= lon_f <= 180):
        flags.append("invalid_coord")
    # Tehran stored as lon/lat would put "latitude" near 51.
    if 50.0 <= lat_f <= 52.5 and 34.5 <= lon_f <= 36.5:
        flags.append("swapped_lat_lon")
    if not (TEHRAN_LAT[0] <= lat_f <= TEHRAN_LAT[1] and TEHRAN_LON[0] <= lon_f <= TEHRAN_LON[1]):
        flags.append("far_from_tehran")
    key = coord_key(lat_f, lon_f)
    group = coord_groups.get(key, [])
    if len(group) > 1:
        flags.append("shared_coordinate")
        names = {normalize_name(item["name"]) for item in group}
        if len(names) > 1:
            flags.append("needs_review")
    nkey = normalize_name(name)
    if nkey and name_counts[nkey] > 1:
        flags.append("duplicate_name")
    return flags


def load_rows(conn: sqlite3.Connection) -> list[dict]:
    sql = "SELECT id, name, category, type, latitude, longitude FROM Poi ORDER BY id"
    rows = []
    for rec in conn.execute(sql):
        rows.append({
            "id": rec["id"],
            "name": rec["name"],
            "category": rec["category"],
            "type": rec["type"],
            "latitude": rec["latitude"],
            "longitude": rec["longitude"],
        })
    return rows


def write_csv(path: Path, fieldnames: list[str], rows: list[dict]) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open("w", encoding="utf-8-sig", newline="") as fh:
        writer = csv.DictWriter(fh, fieldnames=fieldnames, extrasaction="ignore")
        writer.writeheader()
        for row in rows:
            writer.writerow(row)


def fingerprint(path: Path) -> str:
    h = hashlib.sha256()
    h.update(path.read_bytes())
    return h.hexdigest()


def extract(db: Path, out: Path) -> dict:
    before = fingerprint(db)
    wal = Path(str(db) + "-wal")
    shm = Path(str(db) + "-shm")
    had_wal, had_shm = wal.exists(), shm.exists()

    conn = open_poi(db)
    try:
        tables = [r[0] for r in conn.execute(
            "SELECT name FROM sqlite_master WHERE type='table' ORDER BY 1")]
        if "Poi" not in tables:
            raise SystemExit("جدول Poi در منبع نیست")
        cols = [r[1] for r in conn.execute("PRAGMA table_info(Poi)")]
        expected = ["id", "name", "category", "type", "latitude", "longitude"]
        if cols != expected:
            raise SystemExit(f"ستون‌های Poi غیرمنتظره: {cols}")
        raw_rows = load_rows(conn)
        id_counts = Counter(r["id"] for r in raw_rows)
    finally:
        conn.close()

    after = fingerprint(db)
    if after != before:
        raise SystemExit("فایل منبع پس از خواندن تغییر کرد")
    if wal.exists() and not had_wal:
        raise SystemExit("فایل WAL کنار منبع ساخته شد")
    if shm.exists() and not had_shm:
        raise SystemExit("فایل SHM کنار منبع ساخته شد")

    name_counts = Counter(normalize_name(r["name"]) for r in raw_rows)
    coord_groups: dict[str, list[dict]] = defaultdict(list)
    for row in raw_rows:
        key = coord_key(row["latitude"], row["longitude"])
        if key:
            coord_groups[key].append(row)

    raw_out = []
    normalized = []
    duplicates = []
    shared = []
    invalid = []
    cat_counter = Counter()
    type_counter = Counter()

    for row in raw_rows:
        flags = flags_for(row, name_counts, coord_groups)
        name_disp = display_name(row["name"])
        name_norm = normalize_name(row["name"])
        cat = (row["category"] or "").strip()
        typ = (row["type"] or "").strip()
        cat_counter[cat] += 1
        type_counter[typ] += 1
        item = {
            "id": row["id"],
            "name": row["name"] if row["name"] is not None else "",
            "category": row["category"] if row["category"] is not None else "",
            "type": row["type"] if row["type"] is not None else "",
            "latitude": row["latitude"] if row["latitude"] is not None else "",
            "longitude": row["longitude"] if row["longitude"] is not None else "",
        }
        raw_out.append(item)
        norm_item = {
            **item,
            "name_display": name_disp,
            "name_normalized": name_norm,
            "category_trim": cat,
            "type_trim": typ,
            "flags": "|".join(flags),
            "shared_count": len(coord_groups.get(coord_key(row["latitude"], row["longitude"]), [])),
        }
        normalized.append(norm_item)
        if "duplicate_name" in flags or id_counts[row["id"]] > 1:
            duplicates.append(norm_item)
        if "shared_coordinate" in flags:
            peers = coord_groups[coord_key(row["latitude"], row["longitude"])]
            shared.append({
                **norm_item,
                "peer_ids": "|".join(str(p["id"]) for p in peers),
                "peer_names": " | ".join(display_name(p["name"]) for p in peers),
                "status": "Needs Review" if "needs_review" in flags else "Shared Coordinate",
            })
        hard = {"empty_name", "empty_coord", "invalid_coord", "swapped_lat_lon"}
        if hard.intersection(flags) or id_counts[row["id"]] > 1:
            invalid.append(norm_item)

    categories = []
    for cat, n in sorted(cat_counter.items(), key=lambda kv: (-kv[1], kv[0])):
        categories.append({"kind": "category", "name": cat, "count": n})
    for typ, n in sorted(type_counter.items(), key=lambda kv: (-kv[1], kv[0])):
        categories.append({"kind": "type", "name": typ, "count": n})

    write_csv(out / "poi_raw.csv",
              ["id", "name", "category", "type", "latitude", "longitude"], raw_out)
    write_csv(out / "poi_normalized.csv",
              ["id", "name", "name_display", "name_normalized", "category", "category_trim",
               "type", "type_trim", "latitude", "longitude", "flags", "shared_count"],
              normalized)
    write_csv(out / "poi_duplicates.csv",
              ["id", "name", "name_display", "name_normalized", "category", "latitude",
               "longitude", "flags"],
              duplicates)
    write_csv(out / "poi_shared_coordinates.csv",
              ["id", "name", "name_display", "latitude", "longitude", "shared_count",
               "peer_ids", "peer_names", "status", "flags"],
              shared)
    write_csv(out / "poi_invalid.csv",
              ["id", "name", "name_display", "latitude", "longitude", "flags"],
              invalid)
    write_csv(out / "poi_categories.csv", ["kind", "name", "count"], categories)

    unique_names = len({normalize_name(r["name"]) for r in raw_rows})
    unique_raw_names = len({r["name"] for r in raw_rows})
    unique_coords = len({coord_key(r["latitude"], r["longitude"]) for r in raw_rows
                         if r["latitude"] is not None and r["longitude"] is not None})
    summary = {
        "rows": len(raw_rows),
        "unique_ids": len(id_counts),
        "duplicate_ids": sum(1 for n in id_counts.values() if n > 1),
        "id_zero": any(r["id"] == 0 for r in raw_rows),
        "unique_raw_names": unique_raw_names,
        "unique_normalized_names": unique_names,
        "unique_coords": unique_coords,
        "empty_names": sum(1 for r in normalized if "empty_name" in r["flags"]),
        "empty_coords": sum(1 for r in normalized if "empty_coord" in r["flags"]),
        "invalid_coords": sum(1 for r in normalized if "invalid_coord" in r["flags"]),
        "swapped": sum(1 for r in normalized if "swapped_lat_lon" in r["flags"]),
        "far": sum(1 for r in normalized if "far_from_tehran" in r["flags"]),
        "shared_rows": len(shared),
        "shared_groups": sum(1 for g in coord_groups.values() if len(g) > 1),
        "duplicate_name_rows": len(duplicates),
        "invalid_rows": len(invalid),
        "extra_space": sum(1 for r in normalized if "extra_space" in r["flags"]),
        "arabic_letters": sum(1 for r in normalized if "arabic_letters" in r["flags"]),
        "sha256": before,
        "tables_ignored": [t for t in tables if t != "Poi"],
    }
    write_audit(out / "POI_AUDIT.md", summary, shared, normalized)
    return summary


def write_audit(path: Path, summary: dict, shared: list[dict], normalized: list[dict]) -> None:
    lines = [
        "# ممیزی جدول Poi",
        "",
        "منبع فقط جدول `Poi` دیتابیس `old_database_2024` است. فایل با `mode=ro&immutable=1` خوانده شد.",
        "جدول‌های قدیمی Bus و Subway برای شبکه استفاده نشده‌اند.",
        "",
        "## شمارش مستقل",
        "",
        f"- ردیف: {summary['rows']}",
        f"- شناسه یکتا: {summary['unique_ids']}",
        f"- شناسه تکراری: {summary['duplicate_ids']}",
        f"- شناسه صفر موجود است: {'بله' if summary['id_zero'] else 'خیر'}",
        f"- نام خام یکتا: {summary['unique_raw_names']}",
        f"- نام نرمال‌شده یکتا: {summary['unique_normalized_names']}",
        f"- مختصات یکتا: {summary['unique_coords']}",
        f"- نام خالی: {summary['empty_names']}",
        f"- مختصات خالی: {summary['empty_coords']}",
        f"- مختصات نامعتبر: {summary['invalid_coords']}",
        f"- جابه‌جایی عرض و طول: {summary['swapped']}",
        f"- دور از محدوده تهران: {summary['far']}",
        f"- ردیف با مختصات مشترک: {summary['shared_rows']} در {summary['shared_groups']} گروه",
        f"- ردیف با نام تکراری نرمال‌شده: {summary['duplicate_name_rows']}",
        f"- فاصله اضافی در نام: {summary['extra_space']}",
        f"- حروف عربی: {summary['arabic_letters']}",
        f"- SHA-256 منبع: `{summary['sha256']}`",
        "",
        "## قواعد نرمال‌سازی",
        "",
        "- نام منبع دست‌نخورده در `poi_raw.csv` مانده است.",
        "- نام نمایشی فاصله ابتدا و انتها و فاصله‌های تکراری را برمی‌دارد.",
        "- کلید جست‌وجو حروف عربی ي/ك/ة/أ/إ/آ را فارسی می‌کند، رقم فارسی و عربی را لاتین می‌کند، نیم‌فاصله و فاصله و نشانه‌گذاری را برمی‌دارد.",
        "- مکان‌های هم‌مختصات ادغام نشده‌اند.",
        "",
        "## نمونه مختصات مشترک",
        "",
    ]
    shown = set()
    for row in shared:
        key = (row["latitude"], row["longitude"])
        if key in shown:
            continue
        shown.add(key)
        if len(shown) > 12:
            break
        lines.append(f"- {row['latitude']}, {row['longitude']}: {row['peer_names']} → {row['status']}")
    far = [r for r in normalized if "far_from_tehran" in r["flags"]]
    lines += ["", "## مکان‌های دور از محدوده", ""]
    if not far:
        lines.append("موردی نبود.")
    else:
        for row in far:
            lines.append(f"- {row['id']}: {row['name_display']} ({row['latitude']}, {row['longitude']})")
    path.write_text("\n".join(lines) + "\n", encoding="utf-8")


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--db", type=Path, default=DEFAULT_DB)
    parser.add_argument("--out", type=Path, default=DEFAULT_OUT)
    args = parser.parse_args()
    summary = extract(args.db, args.out)
    print(
        f"Poi rows={summary['rows']} unique_names={summary['unique_raw_names']} "
        f"unique_coords={summary['unique_coords']} shared_rows={summary['shared_rows']} "
        f"invalid={summary['invalid_rows']}"
    )


if __name__ == "__main__":
    main()

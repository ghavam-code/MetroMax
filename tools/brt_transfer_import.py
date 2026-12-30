"""Import owner decisions from Metro-BRT-v3.xlsx. Default is a dry run; never rewrites the workbook.

  python tools/brt_transfer_import.py
  python tools/brt_transfer_import.py --apply

Empty or «بررسی نشده» is not approval. «رد» removes only that direction.
Previous confirmed rows stay unless the sheet explicitly rejects them.
"""
from __future__ import annotations

import argparse
from contextlib import closing
import csv
import math
from pathlib import Path

from openpyxl import load_workbook

ROOT = Path(__file__).resolve().parents[1]
DEFAULT_XLSX = ROOT / "work/Metro-BRT-v3.xlsx"
from metro_tools.brt.approved import TRANSFERS as SEED, apply_groups
APK = ROOT / "android/app/src/main/assets/database/brt_transfers.csv"
SOURCE_MAP = ROOT / "data/seed/brt/source_map.csv"
PATTERNS = ROOT / "data/seed/brt/patterns.csv"
ROUTE_STOPS = ROOT / "data/seed/brt/route_stops.csv"
BRT_STATIONS = ROOT / "data/seed/brt/stations.csv"
METRO_STATIONS = ROOT / "data/seed/stations.csv"
QA = ROOT / "work/database-brt-final-qa/04-transfers"
# Excel stores rounded metres; the recomputed great-circle distance must stay this close.
WALK_M_TOLERANCE = 1.5
MAX_WALK_S = 3600
WALK_MPS = 1.25
FIELDS = [
    "metro_id", "platform_id", "line_id", "direction", "walk_m", "walk_s",
    "enter", "exit", "valid", "note",
]
YES = {"تأیید", "تاييد"}
NO = {"رد"}
SKIP = {"", "بررسی نشده", "بررسي نشده", "None"}


def _rows(path: Path) -> list[dict]:
    with path.open(encoding="utf-8-sig", newline="") as fh:
        return list(csv.DictReader(fh))


def key_of(row: dict) -> tuple:
    return int(row["metro_id"]), int(row["platform_id"]), row["line_id"], row["direction"]


def _coords(path: Path) -> dict[int, tuple[float, float]]:
    out = {}
    for row in _rows(path):
        if row.get("lat") and row.get("lon"):
            out[int(row["id"])] = (float(row["lat"]), float(row["lon"]))
    return out


def distance_m(a: tuple[float, float], b: tuple[float, float]) -> float:
    """Great-circle metres, same formula as the interchange review."""
    x, y, u, v = map(math.radians, (*a, *b))
    return 12742017.6 * math.asin(math.sqrt(
        math.sin((x - u) / 2) ** 2 + math.cos(x) * math.cos(u) * math.sin((y - v) / 2) ** 2
    ))


def apk_network():
    """Validate shipped platform memberships without requiring the private seed."""
    import sqlite3

    platforms = {int(r["platform_id"]): r for r in _rows(APK.with_name("brt_platforms.csv"))}
    patterns, members = {}, set()
    uri = APK.with_name("metro.db").as_uri() + "?mode=ro&immutable=1"
    with closing(sqlite3.connect(uri, uri=True)) as db:
        coords = {sid: (lat, lon) for sid, lat, lon in db.execute(
            "select id,lat,lon from station where lat is not null and lon is not null")}
        for rid, lid, ref, sid in db.execute(
            "select r.id,l.id,l.ref,t.station_id from route r join line l on l.id=r.line_id "
            "join route_stop t on t.route_id=r.id where l.id like 'brt-%'"
        ):
            direction = rid.rsplit(":", 1)[-1]
            number = ref.removeprefix("BRT")
            row = dict(line_id=lid, number=number, route_id=rid)
            patterns[lid, direction] = patterns[number, direction] = row
            members.add((sid, lid, direction))
    return platforms, patterns, members, coords, metro_cities()


def load_network():
    platforms = {}
    for row in apply_groups(_rows(SOURCE_MAP)):
        platforms[int(row["station_id"])] = row
    lines = {}
    route_dir = {}
    for row in _rows(PATTERNS):
        lines[(row["line_id"], row["direction"])] = row
        lines[(str(row["number"]), row["direction"])] = row
        route_dir[row["route_id"]] = (row["line_id"], row["direction"])
    members = set()
    for row in _rows(ROUTE_STOPS):
        line_id, direction = route_dir[row["route_id"]]
        members.add((int(row["station_id"]), line_id, direction))
    coords = _coords(METRO_STATIONS)
    coords.update(_coords(BRT_STATIONS))
    cities = metro_cities()
    return platforms, lines, members, coords, cities


CITY_OF_NETWORK = {
    "متروی تهران": "tehran",
    "تندروی تهران": "tehran",
    "متروی کرج": "karaj",
    "متروی مشهد": "mashhad",
    "متروی اصفهان": "isfahan",
    "متروی شیراز": "shiraz",
    "متروی تبریز": "tabriz",
}


def city_key(network: str | None) -> str | None:
    if not network:
        return None
    return CITY_OF_NETWORK.get(network)


def metro_cities() -> dict[int, str]:
    import sqlite3
    db = ROOT / "android/app/src/main/assets/database/metro.db"
    with closing(sqlite3.connect(db.as_uri() + "?mode=ro&immutable=1", uri=True)) as conn:
        rows = conn.execute(
            "select s.id, l.network from station s "
            "join route_stop t on t.station_id=s.id "
            "join route r on r.id=t.route_id join line l on l.id=r.line_id"
        )
        cities: dict[int, str] = {}
        for station_id, network in rows:
            cities.setdefault(int(station_id), network)
        return cities


def line_id_of(line, patterns) -> str:
    text = str(line).strip()
    if text.startswith("brt-"):
        return text
    for (lid, _direction), row in patterns.items():
        if lid == text or str(row["number"]) == text:
            return row["line_id"]
    raise ValueError(f"Unknown BRT line {line}")


def opinion(value) -> str:
    text = "" if value is None else str(value).strip()
    if text in YES:
        return "yes"
    if text in NO:
        return "no"
    if text in SKIP:
        return "skip"
    raise ValueError(f"Unknown opinion {value!r}")


def read_excel(path: Path) -> list[dict]:
    book = load_workbook(path, read_only=True, data_only=True)
    try:
        sheet = book["بررسی سکوها"]
        rows = list(sheet.iter_rows(values_only=True))
    finally:
        book.close()
    header = [str(h).strip() if h is not None else "" for h in rows[0]]
    need = [
        "نظر مترو به سکو", "نظر سکو به مترو", "زمان پیشنهادی (ثانیه)", "یادداشت",
        "شناسه مترو", "شناسه سکو", "خط", "جهت", "متر مستقیم",
    ]
    idx = {name: header.index(name) for name in need}
    out = []
    seen = set()
    for raw in rows[1:]:
        if raw[idx["شناسه مترو"]] is None:
            continue
        item = {
            "metro_id": int(raw[idx["شناسه مترو"]]),
            "platform_id": int(raw[idx["شناسه سکو"]]),
            "line": raw[idx["خط"]],
            "direction": str(raw[idx["جهت"]]).strip(),
            "exit": opinion(raw[idx["نظر مترو به سکو"]]),
            "enter": opinion(raw[idx["نظر سکو به مترو"]]),
            "walk_s": raw[idx["زمان پیشنهادی (ثانیه)"]],
            "note": "" if raw[idx["یادداشت"]] is None else str(raw[idx["یادداشت"]]).strip(),
            "walk_m": raw[idx["متر مستقیم"]],
        }
        k = (item["metro_id"], item["platform_id"], str(item["line"]), item["direction"])
        if k in seen:
            raise ValueError(f"Duplicate Excel row {k}")
        seen.add(k)
        out.append(item)
    return out


def validate(items, platforms, patterns, metro_ids: set[int], members=None, coords=None, cities=None):
    if members is None or coords is None or cities is None:
        _, _, members, coords, cities = load_network()
    errors = []
    for item in items:
        if item["direction"] not in {"B", "R"}:
            errors.append(f"Bad direction {item}")
            continue
        if item["metro_id"] not in metro_ids:
            errors.append(f"Unknown metro {item['metro_id']}")
            continue
        plat = platforms.get(item["platform_id"])
        if not plat:
            errors.append(f"Unknown platform {item['platform_id']}")
            continue
        logical = int(plat["logical_id"])
        if logical not in platforms and logical != item["platform_id"]:
            errors.append(f"Unknown logical stop {logical} for {item['platform_id']}")
        try:
            line_id = line_id_of(item["line"], patterns)
        except ValueError as exc:
            errors.append(str(exc))
            continue
        item["line_id"] = line_id
        if (line_id, item["direction"]) not in patterns and (str(item["line"]), item["direction"]) not in patterns:
            errors.append(f"Unknown line/direction {item}")
            continue
        if (item["platform_id"], line_id, item["direction"]) not in members:
            errors.append(
                f"Platform {item['platform_id']} is not on {line_id} {item['direction']}"
            )
        metro_city = city_key(cities.get(item["metro_id"]))
        platform_city = city_key(cities.get(item["platform_id"]))
        if not metro_city or not platform_city or metro_city != platform_city:
            errors.append(f"City mismatch metro {item['metro_id']} platform {item['platform_id']}")
        metres = float(item["walk_m"])
        if not math.isfinite(metres) or metres <= 0:
            errors.append(f"Bad walk {item}")
            continue
        metro_xy = coords.get(item["metro_id"])
        plat_xy = coords.get(item["platform_id"])
        if not metro_xy or not plat_xy:
            errors.append(f"Missing coordinates {item['metro_id']} {item['platform_id']}")
        else:
            actual = distance_m(metro_xy, plat_xy)
            if abs(actual - metres) > WALK_M_TOLERANCE:
                errors.append(
                    f"Walk mismatch {item['metro_id']}->{item['platform_id']}: excel {metres} computed {actual:.2f}"
                )
            item["walk_m_computed"] = round(actual, 2)
        if item["walk_s"] not in (None, ""):
            seconds = int(item["walk_s"])
            if seconds <= 0 or seconds > MAX_WALK_S or float(item["walk_s"]) != seconds:
                errors.append(f"Bad walk seconds {item}")
            item["walk_s"] = seconds
        else:
            item["walk_s"] = None
    if errors:
        raise ValueError("Invalid transfer rows:\n" + "\n".join(errors))


def metro_station_ids() -> set[int]:
    import sqlite3
    db = ROOT / "android/app/src/main/assets/database/metro.db"
    with closing(sqlite3.connect(db.as_uri() + "?mode=ro&immutable=1", uri=True)) as conn:
        return {row[0] for row in conn.execute(
            "select s.id from station s join route_stop t on t.station_id=s.id "
            "join route r on r.id=t.route_id join line l on l.id=r.line_id "
            "where l.id like 'tehran-%' or l.id like 'karaj-%'"
        )}


def apply_items(current: list[dict], items: list[dict]) -> tuple[list[dict], list[str]]:
    by_key = {key_of(row): dict(row) for row in current}
    log = []
    for item in items:
        k = (item["metro_id"], item["platform_id"], item["line_id"], item["direction"])
        prev = by_key.get(k)
        enter = None if item["enter"] == "skip" else item["enter"] == "yes"
        exit_ = None if item["exit"] == "skip" else item["exit"] == "yes"
        if enter is None and exit_ is None:
            continue
        if prev is None:
            if enter is not True and exit_ is not True:
                log.append(f"skip inactive {k}")
                continue
            if not item["walk_s"]:
                raise ValueError(f"Missing walking time for {k}")
            row = {
                "metro_id": str(item["metro_id"]),
                "platform_id": str(item["platform_id"]),
                "line_id": item["line_id"],
                "direction": item["direction"],
                "walk_m": f"{float(item['walk_m']):.2f}",
                "walk_s": str(item["walk_s"]),
                "enter": "1" if enter is True else "0",
                "exit": "1" if exit_ is True else "0",
                "valid": "1",
                "note": item["note"] or "تأیید مالک",
            }
            if row["enter"] == "0" and row["exit"] == "0":
                continue
            by_key[k] = row
            log.append(f"add {k} enter={row['enter']} exit={row['exit']}")
            continue
        changed = False
        if enter is not None and prev["enter"] != ("1" if enter else "0"):
            prev["enter"] = "1" if enter else "0"
            changed = True
        if exit_ is not None and prev["exit"] != ("1" if exit_ else "0"):
            prev["exit"] = "1" if exit_ else "0"
            changed = True
        if item["walk_s"] is not None and str(item["walk_s"]) != str(prev["walk_s"]):
            prev["walk_s"] = str(item["walk_s"])
            changed = True
        if item["note"] and item["note"] != prev["note"]:
            prev["note"] = item["note"]
            changed = True
        if prev["enter"] == "0" and prev["exit"] == "0":
            del by_key[k]
            log.append(f"remove {k}")
        elif changed:
            by_key[k] = prev
            log.append(f"update {k} enter={prev['enter']} exit={prev['exit']}")
    ordered = [by_key[k] for k in sorted(by_key)] if log else list(current)
    return ordered, log


def write_csv(path: Path, rows: list[dict]) -> None:
    with path.open("w", encoding="utf-8", newline="") as fh:
        writer = csv.DictWriter(fh, fieldnames=FIELDS, lineterminator="\n")
        writer.writeheader()
        for row in rows:
            writer.writerow({name: row[name] for name in FIELDS})


def write_decisions(items: list[dict], folder: Path) -> None:
    path = folder / "owner_decisions.csv"
    fields = [
        "metro_id", "platform_id", "line_id", "direction", "enter", "exit",
        "walk_m", "walk_s", "note",
    ]
    with path.open("w", encoding="utf-8", newline="") as fh:
        writer = csv.DictWriter(fh, fieldnames=fields, lineterminator="\n")
        writer.writeheader()
        for item in items:
            writer.writerow({name: item.get(name, "") for name in fields})


def backup_current() -> Path:
    stamp = __import__("datetime").datetime.now().strftime("%Y%m%d-%H%M%S")
    folder = QA / f"rollback-{stamp}"
    folder.mkdir(parents=True, exist_ok=True)
    folder.joinpath("transfers.seed.csv").write_bytes(SEED.read_bytes())
    folder.joinpath("brt_transfers.apk.csv").write_bytes(APK.read_bytes())
    return folder


def replace_pair(proposed, folder):
    """Prepare both CSVs before switching either. Retain the recovery copies on failure."""
    from tempfile import TemporaryDirectory
    from shutil import copyfile

    with TemporaryDirectory(dir=folder) as temp:
        first, second = Path(temp) / "seed.csv", Path(temp) / "apk.csv"
        write_csv(first, proposed)
        copyfile(first, second)
        if _rows(first) != proposed or _rows(second) != proposed:
            raise ValueError("Transfer staging failed")
        if (SEED.read_bytes() != (folder / "transfers.seed.csv").read_bytes() or
                APK.read_bytes() != (folder / "brt_transfers.apk.csv").read_bytes()):
            raise ValueError("Transfer files changed during review")
        first.replace(SEED)
        try:
            second.replace(APK)
        except OSError:
            copyfile(folder / "transfers.seed.csv", first)
            first.replace(SEED)
            raise


def estimate_seconds(metres):
    """Match TripPlanner's truncation to whole metres before conversion to seconds."""
    if not math.isfinite(metres) or metres <= 0:
        raise ValueError("Invalid walking distance")
    seconds = int(int(metres) / WALK_MPS)
    if not 0 < seconds <= MAX_WALK_S:
        raise ValueError("Walking estimate outside the supported range")
    return seconds


def write_estimates(source, destination):
    """Keep the original manual time column as the only importable walking time."""
    from copy import copy
    from openpyxl.comments import Comment
    from openpyxl.styles import PatternFill
    from openpyxl.utils import get_column_letter

    if destination.suffix.lower() != ".xlsx" or destination.exists():
        raise ValueError("Choose a new xlsx path")
    items = read_excel(source)
    validate(items, *apk_network_args())
    book = load_workbook(source)
    try:
        sheet = book["بررسی سکوها"]
        headers = [c.value for c in sheet[1]]
        if sheet.max_column != 21 or sheet.max_row != len(items) + 1:
            raise ValueError("Unexpected review layout")
        distance = get_column_letter(headers.index("متر مستقیم") + 1)
        manual = get_column_letter(headers.index("زمان پیشنهادی (ثانیه)") + 1)
        sheet["V1"] = "برآورد مستقیم (ثانیه)"
        sheet["W1"] = "منبع زمان"
        sheet["X1"] = "سرعت (متر بر ثانیه)"
        sheet["X2"] = WALK_MPS
        sheet["V1"].comment = Comment(
            "برآورد با فاصلهٔ مستقیم است و مسیر واقعی پیاده یا مجوز عبور نیست. برای ثبت زمان، ستون زمان پیشنهادی را دستی پر کنید.",
            "MetroMax")
        for col in "VWX":
            sheet.column_dimensions[col].width = 28
            sheet[f"{col}1"]._style = copy(sheet[f"{manual}1"]._style)
        for i, item in enumerate(items, 2):
            estimate_seconds(float(item["walk_m"]))
            sheet[f"V{i}"] = f'=IF({manual}{i}="",INT(INT({distance}{i})/$X$2),"")'
            sheet[f"W{i}"] = f'=IF({manual}{i}="","تخمینی از فاصلهٔ مستقیم","ثبت‌شده در فایل")'
            for col in "VW":
                cell = sheet[f"{col}{i}"]
                cell.alignment = copy(sheet[f"{manual}{i}"].alignment)
                cell.fill = PatternFill("solid", fgColor="E0F2FE" if i % 2 else "F0F9FF")
        sheet.auto_filter.ref = f"A1:W{sheet.max_row}"
        book.calculation.fullCalcOnLoad = True
        with destination.open("xb") as stream:
            book.save(stream)
    finally:
        book.close()
    if read_excel(destination) != read_excel(source):
        raise ValueError("Review cells changed unexpectedly")
    return sum(row["walk_s"] is None for row in items)


def apk_network_args():
    """Order shipped network data for the same validator used by the importer."""
    platforms, patterns, members, coords, cities = apk_network()
    return platforms, patterns, metro_station_ids(), members, coords, cities


def run(xlsx: Path, apply: bool, *, apk_only=False) -> dict:
    if apk_only and apply:
        raise ValueError("APK validation is read-only")
    platforms, patterns, members, coords, cities = apk_network() if apk_only else load_network()
    items = read_excel(xlsx)
    validate(items, platforms, patterns, metro_station_ids(), members, coords, cities)
    current = _rows(APK if apk_only else SEED)
    proposed, log = apply_items(current, items)
    opinions = {"yes": 0, "no": 0, "skip": 0}
    for item in items:
        for side in ("enter", "exit"):
            opinions[item[side]] = opinions.get(item[side], 0) + 1
    if apply and proposed != current:
        if _rows(APK) != current:
            raise ValueError("Current transfer files disagree")
        folder = backup_current()
        write_decisions(items, folder)
        report = folder / "transfer_import_diff.txt"
        report.write_text(
            "\n".join([
                f"excel_rows {len(items)}",
                f"current {len(current)}",
                f"proposed {len(proposed)}",
                f"changes {len(log)}",
                f"opinions {opinions}",
                *log,
            ]) + "\n",
            encoding="utf-8",
        )
    result = {
        "excel_rows": len(items),
        "current": len(current),
        "proposed": len(proposed),
        "changes": log,
        "opinions": opinions,
        "applied": False,
    }
    if apply and proposed != current:
        replace_pair(proposed, folder)
        result["applied"] = True
    print(result)
    return result


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--xlsx", type=Path, default=DEFAULT_XLSX)
    parser.add_argument("--apply", action="store_true")
    parser.add_argument("--apk-only", action="store_true", help="Validate against shipped assets only")
    parser.add_argument("--estimates", type=Path, help="Write a separate review copy with estimates")
    args = parser.parse_args()
    if args.estimates:
        if args.apply:
            parser.error("Estimates must not apply decisions")
        print("estimated", write_estimates(args.xlsx, args.estimates))
        return
    run(args.xlsx, args.apply, apk_only=args.apk_only)


if __name__ == "__main__":
    main()

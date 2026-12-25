"""Read-only audit of work/Metro-BRT.xlsx against the shipped metro.db. Never writes the workbook."""
from __future__ import annotations

import csv
import math
import sqlite3
from collections import defaultdict
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
XLSX = ROOT / "work" / "Metro-BRT.xlsx"
DB = ROOT / "android" / "app" / "src" / "main" / "assets" / "database" / "metro.db"
OUT = Path(__file__).resolve().parent
METERS_PER_DEGREE_LAT = 110_540.0


def distance_m(lat1: float, lon1: float, lat2: float, lon2: float) -> float:
    kx = METERS_PER_DEGREE_LAT * math.cos(math.radians((lat1 + lat2) / 2))
    dx = (lon2 - lon1) * kx
    dy = (lat2 - lat1) * METERS_PER_DEGREE_LAT
    return math.hypot(dx, dy)


def rounded(meters: float) -> int:
    return int(round(meters))


def load_network():
    con = sqlite3.connect(f"file:{DB.as_posix()}?mode=ro", uri=True)
    con.row_factory = sqlite3.Row
    stations = {int(r["id"]): dict(r) for r in con.execute("SELECT id, name_fa, lat, lon FROM station")}
    lines = {r["id"]: dict(r) for r in con.execute("SELECT id, name_fa, network FROM line")}
    stops = defaultdict(set)
    for r in con.execute(
        "SELECT rs.station_id, r.line_id FROM route_stop rs JOIN route r ON r.id = rs.route_id"
    ):
        stops[int(r["station_id"])].add(r["line_id"])
    con.close()
    metro, brt = [], []
    for sid, st in stations.items():
        rec = {
            "id": sid,
            "name": st["name_fa"],
            "lat": st["lat"],
            "lon": st["lon"],
            "lines": sorted(stops[sid]),
        }
        tehran = any(lid.startswith("tehran") for lid in stops[sid])
        brt_line = any(lid.startswith("brt") for lid in stops[sid])
        if tehran and sid < 5001:
            metro.append(rec)
        if brt_line or sid >= 5001:
            brt.append(rec)
    return metro, brt, stations


def nearest_pairs(metro, brt):
    located = [b for b in brt if b["lat"] is not None and b["lon"] is not None]
    missing = [b for b in brt if b["lat"] is None or b["lon"] is None]
    rows = []
    for m in metro:
        if m["lat"] is None or m["lon"] is None:
            continue
        best = None
        for b in located:
            d = distance_m(m["lat"], m["lon"], b["lat"], b["lon"])
            if best is None or d < best[0] or (d == best[0] and b["id"] < best[1]["id"]):
                best = (d, b)
        if best is None:
            continue
        d, b = best
        rd = rounded(d)
        if rd <= 600:
            rows.append(
                {
                    "metroStationId": m["id"],
                    "metroName": m["name"],
                    "metroLines": " ".join(m["lines"]),
                    "brtStationId": b["id"],
                    "brtName": b["name"],
                    "brtLines": " ".join(b["lines"]),
                    "distanceM": f"{d:.1f}",
                    "roundedM": rd,
                    "band": "450" if rd <= 450 else "600",
                }
            )
    rows.sort(key=lambda r: (r["band"], r["roundedM"], r["metroStationId"]))
    return rows, missing


def read_xlsx():
    try:
        import openpyxl
    except ImportError:
        return None
    wb = openpyxl.load_workbook(XLSX, read_only=True, data_only=True)
    sheets = {}
    for name in wb.sheetnames:
        ws = wb[name]
        rows = []
        for i, row in enumerate(ws.iter_rows(values_only=True)):
            rows.append([("" if c is None else c) for c in row])
        sheets[name] = rows
    wb.close()
    return sheets


def write_csv(path: Path, rows: list[dict], fields: list[str]) -> None:
    with path.open("w", encoding="utf-8-sig", newline="") as f:
        w = csv.DictWriter(f, fieldnames=fields)
        w.writeheader()
        for row in rows:
            w.writerow({k: row.get(k, "") for k in fields})


def main() -> None:
    metro, brt, stations = load_network()
    candidates, missing = nearest_pairs(metro, brt)
    write_csv(
        OUT / "candidates.csv",
        candidates,
        [
            "metroStationId",
            "metroName",
            "metroLines",
            "brtStationId",
            "brtName",
            "brtLines",
            "distanceM",
            "roundedM",
            "band",
        ],
    )
    write_csv(
        OUT / "missing_coordinates.csv",
        [
            {
                "brtStationId": b["id"],
                "brtName": b["name"],
                "brtLines": " ".join(b["lines"]),
                "lat": "",
                "lon": "",
            }
            for b in sorted(missing, key=lambda x: x["id"])
        ],
        ["brtStationId", "brtName", "brtLines", "lat", "lon"],
    )
    sheets = read_xlsx()
    discrepancies = []
    basij = next((c for c in candidates if c["metroStationId"] == 142), None)
    if basij:
        discrepancies.append(
            {
                "kind": "owner_example_basij",
                "detail": f"metro 142 -> BRT {basij['brtStationId']} {basij['brtName']} {basij['distanceM']} m",
            }
        )
    tajrish = [c for c in candidates if "تجریش" in str(c["metroName"])]
    for c in tajrish:
        discrepancies.append(
            {
                "kind": "tajrish",
                "detail": f"metro {c['metroStationId']} -> BRT {c['brtStationId']} {c['brtName']} {c['distanceM']} m",
            }
        )
    if sheets:
        (OUT / "xlsx_sheets.txt").write_text(
            "\n".join(f"{name}: {len(rows)} rows" for name, rows in sheets.items()),
            encoding="utf-8",
        )
        mentioned = defaultdict(list)
        xlsx_pairs = {}
        for name in ("تا ۴۵۰ متر", "بررسی تکمیلی"):
            rows = sheets.get(name) or []
            for row in rows[1:]:
                if len(row) < 11:
                    continue
                try:
                    mid, bid = int(row[9]), int(row[10])
                except (TypeError, ValueError):
                    continue
                mentioned[mid].append(name)
                xlsx_pairs[mid] = (bid, row[5], name, row[7] if len(row) > 7 else "")
        for mid, names in mentioned.items():
            if len(names) > 1:
                discrepancies.append(
                    {"kind": "metro_repeated_in_xlsx", "detail": f"{mid} in {names}"}
                )
        calc_by_metro = {c["metroStationId"]: c for c in candidates}
        for mid, calc in calc_by_metro.items():
            got = xlsx_pairs.get(mid)
            if got is None:
                discrepancies.append(
                    {
                        "kind": "in_calc_not_xlsx",
                        "detail": f"{mid} {calc['metroName']} -> {calc['brtStationId']} {calc['distanceM']} m",
                    }
                )
                continue
            if got[0] != calc["brtStationId"]:
                discrepancies.append(
                    {
                        "kind": "brt_mismatch",
                        "detail": f"{mid}: xlsx {got[0]} calc {calc['brtStationId']}",
                    }
                )
        for mid in sorted(set(xlsx_pairs) - set(calc_by_metro)):
            discrepancies.append({"kind": "in_xlsx_not_calc", "detail": str(mid)})
    write_csv(OUT / "discrepancies.csv", discrepancies, ["kind", "detail"])
    summary = {
        "metro": len(metro),
        "brt": len(brt),
        "candidates_450": sum(1 for c in candidates if c["band"] == "450"),
        "candidates_600": sum(1 for c in candidates if c["band"] == "600"),
        "candidates_total": len(candidates),
        "missing": [b["id"] for b in missing],
        "xlsx": None if sheets is None else {k: len(v) for k, v in sheets.items()},
        "basij": basij,
    }
    (OUT / "audit_summary.json").write_text(
        __import__("json").dumps(summary, ensure_ascii=False, indent=2), encoding="utf-8"
    )
    print(summary)


if __name__ == "__main__":
    main()

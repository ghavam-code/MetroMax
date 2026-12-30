"""Build the station-guide places and the owner review workbook from assigned POIs.

  python tools/poi_guide_build.py [--write]

Existing metro guide rows stay as they are. A second run replaces only rows whose
source key is `z`, so the import stays idempotent. Descriptions are not invented.
"""
from __future__ import annotations

import argparse
import csv
import json
from collections import defaultdict
from pathlib import Path

from openpyxl import Workbook
from openpyxl.styles import Alignment, Font, PatternFill
from openpyxl.utils import get_column_letter
from openpyxl.worksheet.datavalidation import DataValidation

try:
    from poi_assign import DEFAULT_OUT as ASSIGN_OUT
    from poi_assign import NEAR_M, assign, load_network
    from poi_english import english_for, load_known
    from poi_extract import display_name, normalize_name
except ImportError:
    from tools.poi_assign import DEFAULT_OUT as ASSIGN_OUT
    from tools.poi_assign import NEAR_M, assign, load_network
    from tools.poi_english import english_for, load_known
    from tools.poi_extract import display_name, normalize_name

REPO = Path(__file__).resolve().parents[1]
GUIDE = REPO / "android/app/src/main/assets/guide/attractions.json"
QA = REPO / "work/poi-brt-final-qa/04-guide"
SOURCE_KEY = "z"
SOURCE = {
    "title": "جدول مکان‌های دیتابیس قدیمی حمل‌ونقل تهران (۱۴۰۳)",
    "url": "",
}


def load_assignment() -> list[dict]:
    path = ASSIGN_OUT / "poi_assignment.csv"
    if not path.exists():
        assign(ASSIGN_OUT)
    with path.open(encoding="utf-8-sig", newline="") as fh:
        return list(csv.DictReader(fh))


def metres(value: str) -> float | None:
    if value is None or value == "":
        return None
    return float(value)


def round_display(distance: float) -> int:
    """Whole metres that never round a sub-500 m place up to 500."""
    return max(1, int(distance))


def existing_guide() -> dict:
    return json.loads(GUIDE.read_text(encoding="utf-8"))


def original_places(data: dict) -> list[dict]:
    return [p for p in data["places"] if str(p.get("src", "")) != SOURCE_KEY]


def build_places(rows: list[dict], known: dict[str, str], logical=None) -> tuple[list[dict], list[dict], dict]:
    if logical is None:
        logical = load_network()["logical"]
    metro_added = []
    brt_added = []
    seen_metro = set()
    seen_brt = set()
    stats = defaultdict(int)

    for row in rows:
        name = display_name(row["name_display"] or row["name"])
        n_en = english_for(name, known)
        if any("\u0600" <= ch <= "\u06FF" for ch in n_en) or not n_en.strip():
            raise SystemExit(f"نام انگلیسی نامعتبر برای {name}: {n_en}")
        metro_d = metres(row["metro_distance_m"])
        brt_d = metres(row["brt_distance_m"])
        if row["add_metro"] == "1" and metro_d is not None and metro_d < NEAR_M:
            sid = int(row["metro_id"])
            key = (sid, normalize_name(name))
            if key not in seen_metro:
                seen_metro.add(key)
                metro_added.append({
                    "s": sid,
                    "n": name,
                    "c": row["category_key"],
                    "d": "",
                    "src": SOURCE_KEY,
                    "nEn": n_en,
                    "dEn": "",
                    "m": round_display(metro_d),
                    "poi": int(row["id"]),
                    "lat": float(row["latitude"]),
                    "lon": float(row["longitude"]),
                })
                stats["metro_added"] += 1
        if row["add_brt"] == "1" and brt_d is not None and brt_d < NEAR_M:
            sid = int(row["brt_logical_id"])
            # Cached assignments can predate an approved platform merge.
            sid = logical.get(sid, sid)
            key = (sid, normalize_name(name))
            if key not in seen_brt:
                seen_brt.add(key)
                item = {
                    "s": sid,
                    "n": name,
                    "c": row["category_key"],
                    "d": "",
                    "src": SOURCE_KEY,
                    "nEn": n_en,
                    "dEn": "",
                    "m": round_display(brt_d),
                    "p": int(row["brt_closer_platform"] or row["brt_platform_id"]),
                    "poi": int(row["id"]),
                    "lat": float(row["latitude"]),
                    "lon": float(row["longitude"]),
                }
                brt_added.append(item)
                stats["brt_added"] += 1
        if row["add_metro"] == "1" and row["add_brt"] == "1":
            stats["both_added"] += 1
    stats["brt_logical_with_places"] = len({p["s"] for p in brt_added})
    return metro_added, brt_added, stats


def write_guide(data: dict, metro_added: list[dict], brt_added: list[dict], logical: dict[int, int]) -> dict:
    kept = original_places(data)
    sources = dict(data.get("sources") or {})
    sources[SOURCE_KEY] = SOURCE
    places = kept + metro_added + brt_added
    # Stable order: original rows first, then new rows by station then poi id.
    new = metro_added + brt_added
    new.sort(key=lambda p: (p["s"], p.get("poi", 0), p["n"]))
    out = {
        "version": 4,
        "sources": sources,
        "places": kept + new,
        "facilities": data.get("facilities", []),
        "brtLogical": {str(k): v for k, v in sorted(logical.items())},
    }
    GUIDE.write_text(json.dumps(out, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    return out


def excel_status(row: dict, written_poi: set[int]) -> tuple[str, str]:
    poi = int(row["id"])
    if poi in written_poi:
        return "اضافه شد", ""
    reasons = []
    if row.get("true_duplicate_of"):
        reasons.append("تکرار همان نام و نقطه")
    metro_d = metres(row["metro_distance_m"])
    brt_d = metres(row["brt_distance_m"])
    if row.get("metro_existing_name"):
        reasons.append("در راهنمای قبلی همین مترو هست")
    if (metro_d is None or metro_d >= NEAR_M) and (brt_d is None or brt_d >= NEAR_M):
        reasons.append("فاصله کمتر از ۵۰۰ متر نیست")
    if row.get("coord_status") == "Needs Review":
        reasons.append("مختصات مشترک؛ برای بررسی مالک")
    if not reasons:
        reasons.append(row.get("reason") or "نمایش داده نشد")
    far = (metro_d is None or metro_d >= NEAR_M) and (brt_d is None or brt_d >= NEAR_M)
    return ("دور / خارج از نمایش خودکار" if far else "اضافه نشد"), "؛ ".join(reasons)


def write_excel(rows: list[dict], written_poi: set[int], known: dict[str, str], path: Path) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    book = Workbook()
    sheets = {
        "01-Summary": book.active,
        "02-All-POI": book.create_sheet("02-All-POI"),
        "03-BRT": book.create_sheet("03-BRT"),
        "04-Metro": book.create_sheet("04-Metro"),
        "05-Both": book.create_sheet("05-Both"),
        "06-Duplicates": book.create_sheet("06-Duplicates"),
        "07-Shared-Coordinates": book.create_sheet("07-Shared-Coordinates"),
        "08-Far-Places": book.create_sheet("08-Far-Places"),
        "09-Needs-Review": book.create_sheet("09-Needs-Review"),
        "10-Categories": book.create_sheet("10-Categories"),
    }
    sheets["01-Summary"].title = "01-Summary"

    columns = [
        "شناسه Poi", "نام فارسی اصلی", "نام فارسی نمایشی", "نام انگلیسی", "دسته‌بندی",
        "Latitude", "Longitude", "نزدیک‌ترین ایستگاه BRT", "شماره خط BRT", "شناسه سکوی BRT",
        "جهت", "فاصله BRT به متر", "نزدیک‌ترین مترو", "خط مترو", "شناسه مترو",
        "فاصله مترو به متر", "وضعیت تکراری بودن", "وضعیت اعتبار مختصات",
        "وضعیت اضافه شدن به اپلیکیشن", "دلیل اضافه نشدن", "لینک موقعیت مکان",
        "لینک موقعیت ایستگاه", "وضعیت تأیید مالک", "توضیحات",
    ]

    def values(row: dict) -> list:
        status, reason = excel_status(row, written_poi)
        name = display_name(row["name_display"] or row["name"])
        station_link = row["brt_link"] if row["closest"] == "BRT" else row["metro_link"]
        dup = "تکرار" if row.get("true_duplicate_of") else (
            "موجود در راهنما" if row.get("metro_existing_name") else "خیر")
        return [
            int(row["id"]),
            row["name"],
            name,
            english_for(name, known),
            row["category"],
            float(row["latitude"]),
            float(row["longitude"]),
            row["brt_logical_name"],
            row["brt_line"],
            row["brt_closer_platform"] or row["brt_platform_id"],
            row["brt_direction"],
            None if row["brt_distance_m"] == "" else float(row["brt_distance_m"]),
            row["metro_name"],
            row["metro_line"],
            int(row["metro_id"]) if row["metro_id"] else None,
            None if row["metro_distance_m"] == "" else float(row["metro_distance_m"]),
            dup,
            row.get("coord_status", ""),
            status,
            reason,
            row["poi_link"],
            station_link,
            "",
            row.get("brt_band", ""),
        ]

    def fill(sheet, subset):
        sheet.append(columns)
        for row in subset:
            sheet.append(values(row))
            last = sheet.max_row
            sheet.cell(last, 21).hyperlink = row["poi_link"]
            sheet.cell(last, 21).style = "Hyperlink"
            link = row["brt_link"] if row["closest"] == "BRT" else row["metro_link"]
            if link:
                sheet.cell(last, 22).hyperlink = link
                sheet.cell(last, 22).style = "Hyperlink"
        style_sheet(sheet)

    fill(sheets["02-All-POI"], rows)
    fill(sheets["03-BRT"], [r for r in rows if metres(r["brt_distance_m"]) is not None and metres(r["brt_distance_m"]) < NEAR_M])
    fill(sheets["04-Metro"], [r for r in rows if metres(r["metro_distance_m"]) is not None and metres(r["metro_distance_m"]) < NEAR_M])
    fill(sheets["05-Both"], [r for r in rows
                             if metres(r["brt_distance_m"]) is not None and metres(r["brt_distance_m"]) < NEAR_M
                             and metres(r["metro_distance_m"]) is not None and metres(r["metro_distance_m"]) < NEAR_M])
    fill(sheets["06-Duplicates"], [r for r in rows if r.get("true_duplicate_of") or r.get("metro_existing_name")])
    fill(sheets["07-Shared-Coordinates"], [r for r in rows if r.get("shared_coordinate") == "1"])
    fill(sheets["08-Far-Places"], [r for r in rows
                                  if (metres(r["brt_distance_m"]) or 0) >= 1000
                                  and (metres(r["metro_distance_m"]) or 0) >= 1000])
    fill(sheets["09-Needs-Review"], [r for r in rows if r.get("coord_status") == "Needs Review"
                                     or (metres(r["brt_distance_m"]) or 0) >= 500
                                     and (metres(r["brt_distance_m"]) or 9999) < 1000])

    cats = defaultdict(int)
    for row in rows:
        cats[row["category"]] += 1
    cat_sheet = sheets["10-Categories"]
    cat_sheet.append(["دسته‌بندی منبع", "تعداد", "کلید راهنما"])
    for name, n in sorted(cats.items(), key=lambda kv: (-kv[1], kv[0])):
        key = next((r["category_key"] for r in rows if r["category"] == name), "")
        cat_sheet.append([name, n, key])
    style_sheet(cat_sheet)

    summary = sheets["01-Summary"]
    added = sum(1 for r in rows if int(r["id"]) in written_poi)
    summary.append(["مورد", "مقدار"])
    for label, value in [
        ("تعداد مکان خام", len(rows)),
        ("اضافه شده به اپ", added),
        ("نزدیک BRT زیر ۵۰۰ متر", sum(1 for r in rows if (metres(r["brt_distance_m"]) or 9999) < NEAR_M)),
        ("نزدیک مترو زیر ۵۰۰ متر", sum(1 for r in rows if (metres(r["metro_distance_m"]) or 9999) < NEAR_M)),
        ("نزدیک هر دو", sum(1 for r in rows
                           if (metres(r["brt_distance_m"]) or 9999) < NEAR_M
                           and (metres(r["metro_distance_m"]) or 9999) < NEAR_M)),
        ("دور از هر دو زیر ۵۰۰", sum(1 for r in rows
                                    if (metres(r["brt_distance_m"]) or 0) >= NEAR_M
                                    and (metres(r["metro_distance_m"]) or 0) >= NEAR_M)),
        ("مختصات مشترک", sum(1 for r in rows if r.get("shared_coordinate") == "1")),
    ]:
        summary.append([label, value])
    style_sheet(summary)
    book.save(path)


def style_sheet(sheet) -> None:
    sheet.freeze_panes = "A2"
    sheet.auto_filter.ref = sheet.dimensions
    sheet.sheet_view.rightToLeft = True
    header_fill = PatternFill("solid", fgColor="122E48")
    header_font = Font(name="Tahoma", bold=True, color="FFFFFF")
    for cell in sheet[1]:
        cell.fill = header_fill
        cell.font = header_font
        cell.alignment = Alignment(horizontal="center", vertical="center", wrap_text=True)
    for row in sheet.iter_rows(min_row=2):
        for cell in row:
            cell.alignment = Alignment(horizontal="center", vertical="center", wrap_text=True)
            cell.font = Font(name="Tahoma")
    for idx in range(1, sheet.max_column + 1):
        sheet.column_dimensions[get_column_letter(idx)].width = 22
    if sheet.max_column >= 23:
        dv = DataValidation(type="list", formula1='"بررسی نشده,تأیید,رد"')
        sheet.add_data_validation(dv)
        dv.add(f"W2:W{max(2, sheet.max_row)}")


def build(write: bool) -> dict:
    rows = load_assignment()
    known = load_known()
    data = existing_guide()
    kept = original_places(data)
    net = load_network()
    metro_added, brt_added, stats = build_places(rows, known, net["logical"])
    written_poi = {p["poi"] for p in metro_added + brt_added}
    QA.mkdir(parents=True, exist_ok=True)
    excel = QA / "POI-Station-Review.xlsx"
    write_excel(rows, written_poi, known, excel)
    result = {
        "kept_original": len(kept),
        "metro_added": stats["metro_added"],
        "brt_added": stats["brt_added"],
        "both_added": stats["both_added"],
        "brt_logical_with_places": stats["brt_logical_with_places"],
        "excel": str(excel),
        "written": False,
    }
    if write:
        out = write_guide(data, metro_added, brt_added, net["logical"])
        result["places_total"] = len(out["places"])
        result["written"] = True
        result["guide_bytes"] = GUIDE.stat().st_size
    (QA / "guide_build.json").write_text(json.dumps(result, ensure_ascii=False, indent=2), encoding="utf-8")
    print(json.dumps(result, ensure_ascii=False))
    return result


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--write", action="store_true")
    args = parser.parse_args()
    build(args.write)


if __name__ == "__main__":
    main()

"""Reproduce the owner's v164 decision, without touching private seeds or source books."""
import argparse
import sqlite3
from pathlib import Path
from openpyxl import load_workbook
import brt_transfer_import as brt


def set_version(old: int, new: int):
    """Reproduce a supplement-only generation bump without rebuilding any network rows."""
    meta = brt.APK.with_name("metro.meta.json")
    text = meta.read_text(encoding="utf-8")
    field = f'"data_version": {old},'
    if new <= old or text.count(field) != 1:
        raise ValueError("Check the previous generation")
    with sqlite3.connect(brt.APK.with_name("metro.db").as_uri() + "?mode=rw", uri=True) as db:
        changed = db.execute("update meta set value=? where key='data_version' and value=?", (str(new), str(old)))
        if changed.rowcount != 1 or db.execute("pragma integrity_check").fetchall() != [("ok",)]:
            raise ValueError("Unexpected network generation or invalid database")
        meta.write_bytes(text.replace(field, f'"data_version": {new},').encode())


def prepare(folder: Path, apply_assets: bool):
    source = brt.ROOT / "work/Metro-BRT-v3.xlsx"
    review = brt.ROOT / "work/memory-offline-final-qa/BRT-Platform-Review.xlsx"
    folder.mkdir(parents=True, exist_ok=True)
    transfers = folder / "Metro-BRT-v3-approved.xlsx"
    pairs = folder / "BRT-Platform-Review-approved.xlsx"
    if transfers.exists() or pairs.exists():
        raise ValueError("Choose a fresh output directory to preserve reviewed files")
    platforms, patterns, members, coords, cities = brt.apk_network()
    if not {(101152, "brt-6", "B"), (101130, "brt-6", "R")} <= members:
        raise ValueError("Laleh memberships changed")
    book = load_workbook(review)
    for name, count in (("Nearby_Ungrouped", 1), ("Grouped_Over_50m", 40)):
        sheet = book[name]
        if sheet.max_row != count + 1 or sheet.cell(1, 22).value != "تصمیم مالک":
            raise ValueError(name)
        for row in sheet.iter_rows(min_row=2):
            a, b = [row[i].value for i in (4, 13)]
            same = platforms[a]["logical_id"] == platforms[b]["logical_id"]
            if count == 1:
                if (a, b) != (101152, 101130) or any(row[i].value != "پایانه لاله" for i in (1, 10)):
                    raise ValueError("Laleh workbook mismatch")
            elif not same:
                raise ValueError((a, b))
            if row[21].value:
                raise ValueError("Review already edited")
            row[21].value = "ادغام منطقی" if count == 1 else "حفظ گروه"
    items = brt.read_excel(source)
    if len(items) != 137 or any(x[k] != "skip" for x in items for k in ("enter", "exit")):
        raise ValueError("Owner workbook changed")
    brt.write_estimates(source, transfers)
    decisions = load_workbook(transfers)
    sheet = decisions["بررسی سکوها"]
    for row in sheet.iter_rows(min_row=2):
        if row[11].value or any(row[i].value not in (None, "1", 1) for i in (19, 20)):
            raise ValueError(f"Check restrictions at row {row[0].row}")
        row[8].value = row[9].value = "تأیید"
        if row[10].value is None:
            row[10].value = row[21].value = brt.estimate_seconds(float(row[5].value))
            row[22].value = "تخمینی از فاصلهٔ مستقیم"
            row[11].value = "تخمین از فاصله مستقیم"
        else:
            row[21].value = None
            row[22].value = "ثبت‌شده در فایل"
    decisions.save(transfers)
    approved = brt.read_excel(transfers)
    brt.validate(approved, platforms, patterns, brt.metro_station_ids(), members, coords, cities)
    current = brt._rows(brt.SEED)
    proposed, changes = brt.apply_items(current, approved)
    if len(proposed) != 137 or any(r["enter"] != "1" or r["exit"] != "1" or r["valid"] != "1" for r in proposed):
        raise ValueError("Unexpected transfer set")
    if any(r not in proposed for r in current):
        raise ValueError("Existing transfer would change")
    book.save(pairs)
    print(len(proposed), "pairs,", len(changes), "changes")
    if apply_assets:
        if changes:
            raise ValueError("Historical decisions cannot overwrite the current operational set")
        brt.write_csv(brt.APK, current)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("folder", type=Path)
    parser.add_argument("--apply-transfers", action="store_true")
    parser.add_argument("--generation", nargs=2, type=int, metavar=("OLD", "NEW"))
    args = parser.parse_args()
    if args.generation and not args.apply_transfers:
        parser.error("--generation requires --apply-transfers")
    prepare(args.folder, args.apply_transfers)
    if args.generation:
        set_version(*args.generation)

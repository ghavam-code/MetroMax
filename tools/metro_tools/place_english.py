"""Reviewed English labels for packed city-map places.

The durable table is data/seed/map_place_english.csv. A row is keyed by city, kind,
metre coordinates and the Persian name, so two places that share a name stay apart.
OSM name:en is used only when the table has no row. Regeneration reads this table
and does not invent a label that is missing from it.
"""
from __future__ import annotations

import csv
import re
from pathlib import Path

from . import paths

TABLE = paths.SEED / "map_place_english.csv"
FIELDS = ["city", "kind", "x", "y", "name_fa", "name_en", "source", "note"]
_DIGITS = str.maketrans("۰۱۲۳۴۵۶۷۸۹٠١٢٣٤٥٦٧٨٩", "01234567890123456789")
_ZONE = re.compile(r"^ناحیه\s+([0-9۰-۹]+)$")
_DISTRICT = re.compile(r"^منطقه\s+([0-9۰-۹]+)$")


def latin_digits(text: str) -> str:
    return (text or "").translate(_DIGITS)


def pattern_english(name_fa: str, city: str) -> tuple[str, str] | None:
    """Numbered municipal zones already use Zone N / District N on the same maps."""
    name = latin_digits(name_fa).strip()
    zone = _ZONE.match(name)
    if zone:
        return f"Zone {int(zone.group(1))}", "verified"
    district = _DISTRICT.match(name)
    if district:
        word = "Zone" if city == "shiraz" else "District"
        return f"{word} {int(district.group(1))}", "verified"
    if name in {"020", "021"} or name_fa in {"۰۲۰", "۰۲۱"}:
        return latin_digits(name_fa), "existing_latin"
    return None


def load_table(path: Path | None = None) -> dict[tuple[str, int, int, int, str], dict]:
    src = path or TABLE
    if not src.exists():
        return {}
    rows = {}
    with src.open(encoding="utf-8-sig", newline="") as f:
        for row in csv.DictReader(f):
            key = (row["city"], int(row["kind"]), int(row["x"]), int(row["y"]), row["name_fa"])
            rows[key] = row
    return rows


def english_for(city: str, kind: int, x: int, y: int, name_fa: str, table: dict | None = None) -> str:
    rows = table if table is not None else load_table()
    row = rows.get((city, kind, x, y, name_fa))
    if row and (row.get("name_en") or "").strip():
        return row["name_en"].strip()
    patterned = pattern_english(name_fa, city)
    return patterned[0] if patterned else ""

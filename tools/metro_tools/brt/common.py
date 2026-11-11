"""What every part shares: the seed's place, the line colours, a stop and a line, and how names are cleaned and compared."""
from __future__ import annotations

import json
import math
import re
from collections import defaultdict
from dataclasses import dataclass, field
from pathlib import Path

from .. import osm, paths
from ..seed import read_csv, write_csv, LINE_FIELDS, STATION_FIELDS, ROUTE_FIELDS, ROUTE_STOP_FIELDS, \
    LINES_CSV, STATIONS_CSV, ROUTES_CSV, ROUTE_STOPS_CSV


SEED_DIR = paths.SEED / "brt"
GUIDE_CSV = "guide_order.csv"
RAW_FILE = paths.OSM_RAW / "brt.json"
NETWORK = "تندروی تهران"
FIRST_STATION_ID = 5001
BBOX = (35.55, 51.10, 35.85, 51.65)

# Trunk lines are numbered 101..110 in OSM (line 1 = 101); others (e.g. 161) are feeders.
TRUNK_REFS = range(101, 111)

# Passenger-facing line colours of the BRT map (OSM has none); a stable fallback per number.
COLORS = {
    1: "#D32F2F", 2: "#7B1FA2", 3: "#EC407A", 4: "#4FC3F7", 5: "#43A047",
    6: "#F9A825", 7: "#78909C", 8: "#FB8C00", 9: "#6D4C41", 10: "#00897B",
}

_SAMANEH = re.compile(r"\s*[-–،,]?\s*سامانه\s*([0-9۰-۹]+)\s*تندرو\s*$")
_DIRECTION = re.compile(r"\s*[،,]?\s*(شمال|جنوب|شرق|غرب)\s*به\s*(شمال|جنوب|شرق|غرب)\s*$")
_PREFIX = re.compile(r"^\s*(ایستگاه|ايستگاه)\s*(اتوبوس)?\s*(تندرو|بی\s*آر\s*تی|BRT)?\s*", re.IGNORECASE)
_DIGITS = str.maketrans("۰۱۲۳۴۵۶۷۸۹", "0123456789")
_TO_PERSIAN = str.maketrans("0123456789", "۰۱۲۳۴۵۶۷۸۹")

#: Two stop nodes of one line closer than this are one station (platforms of both directions).
MERGE_M = 250


#: BRT route relations seen in OSM (Nov 2026); fetched by id too, as a server under load
#: sometimes answers the tag search with nothing.
KNOWN_RELATIONS = (6696408, 9627636, 12107038, 12254606, 12447364, 17553175)


@dataclass
class Stop:
    name_fa: str
    lat: float | None
    lon: float | None
    osm_ids: set[int] = field(default_factory=set)

    @property
    def located(self) -> bool:
        return self.lat is not None and self.lon is not None


@dataclass
class BrtLine:
    number: int
    stops: list[Stop] = field(default_factory=list)   # in order along the line


def clean_name(name: str) -> tuple[str, int | None]:
    """'باغ فردوس، جنوب به شمال - سامانه ۷ تندرو' -> ('باغ فردوس', 7)."""
    number = None
    m = _SAMANEH.search(name)
    if m:
        number = int(m.group(1).translate(_DIGITS))
        name = name[:m.start()]
    name = _DIRECTION.sub("", name)
    name = _PREFIX.sub("", name).strip(" -–،,")
    return osm.clean_name_fa(name), number


def _xy(lat: float, lon: float) -> tuple[float, float]:
    """Metres on a local plane (enough for ordering and merging within the city)."""
    return lon * 111_320 * math.cos(math.radians(35.7)), lat * 110_540


_GENERIC = re.compile(r"\(.*?\)|میدان|پایانه|ترمینال|ایستگاه|تقاطع|مترو|شهید|دکتر|آیت\s*الله|اسلامی")


def name_key(name: str) -> str:
    """Spelling-insensitive key for matching a guide's station to an OSM stop:
    'میدان امام حسین (ع)' and 'امام حسین' match; 'انقلاب شمالی' and 'انقلاب جنوبی' do not."""
    return osm.merge_key(_GENERIC.sub("", osm.clean_name_fa(name)))


def _words(name: str) -> set[str]:
    return {w for w in re.split(r"[\s\-–،,]+", _GENERIC.sub(" ", osm.clean_name_fa(name))) if w and w != "و"}


def _fits(guide_name: str, osm_name: str) -> bool:
    """Every word of one name is in the other ("دانشگاه شریف" in "دانشگاه صنعتی شریف"), or
    most words are shared ("دانشگاه آزاد علوم تحقیقات" / "دانشگاه علوم و تحقیقات")."""
    a, b = _words(guide_name), _words(osm_name)
    if not a or not b:
        return False
    return a <= b or b <= a or len(a & b) / len(a | b) >= 0.6

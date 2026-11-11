"""Tehran BRT (bus rapid transit) from OpenStreetMap -> data/seed/brt/*.csv.

OSM knows only part of the network (Nov 2026: route relations for a few lines and
about 90 stop nodes named "... - سامانه N تندرو"). The order and the full set of stations
come from data/seed/brt/guide_order.csv (hand-editable, from a public guide); OSM gives
the positions it has, matched by name. Stations it lacks are kept without a position and
get one from GPS-marked rides. Kept apart from the metro seed so
that re-fetching either never touches the other; station ids start at FIRST_STATION_ID.


The parts: `common`, `fetch`, `parse`, `guide`, `seedio`, `layout`, `official` (see each file). Everything is re-exported here, so `brt.parse`, `brt.SEED_DIR`... work as before.
"""
from .common import BBOX, BrtLine, COLORS, FIRST_STATION_ID, GUIDE_CSV, KNOWN_RELATIONS, MERGE_M, NETWORK, RAW_FILE, SEED_DIR, Stop, TRUNK_REFS, _DIGITS, _DIRECTION, _GENERIC, _PREFIX, _SAMANEH, _TO_PERSIAN, _fits, _words, _xy, clean_name, name_key  # noqa: F401
from .fetch import _query, build_queries, fetch  # noqa: F401
from .parse import _insert_by_position, _merge, _order_along_axis, parse  # noqa: F401
from .guide import NEIGHBOUR_MERGE_M, _SIDE_WORD, _collapse_sides, _merge_neighbours, apply_guide  # noqa: F401
from .seedio import write_seed  # noqa: F401
from .layout import LAYOUT_NEIGHBOURS, LAYOUT_SOFTEN_M, MARK_FIX_ACCURACY_M, MARK_FIX_WINDOW_MS, _fill_along_routes, _solve3, layout, place_from_marks  # noqa: F401
from .official import OFFICIAL_FILE, SIDES_MERGE_M, _DEST, _POINT, _SIDE, _merge_sides, _official_name, combine, parse_official  # noqa: F401

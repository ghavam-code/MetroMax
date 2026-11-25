"""The cities whose metro the app shows, for the PC tools (the app's twin is android/.../model/City.kt; the test
tests/test_cities.py checks the two agree).

Each city has its own map plane (origin LAT0/LON0: the city's middle, so distances are true there; the app projects
with the same origin), the box its street map and its panning are limited to, and its map files in the app's assets.
"""

from dataclasses import dataclass

from . import paths


@dataclass(frozen=True)
class City:
    slug: str
    name_fa: str
    networks: tuple[str, ...]
    lat0: float
    lon0: float
    bbox: tuple[float, float, float, float]      # south, west, north, east
    roads_asset: str                              # under assets/
    borders_asset: str
    # Overpass: the borders drawn (province names to keep; cities / towns by name pattern)
    provinces: tuple[str, ...] = ()
    towns: str = ""

    @property
    def raw_dir(self):
        """Downloaded OSM tiles of this city's street map (Tehran's predate the other cities: no suffix)."""
        return paths.OSM_RAW / ("basemap" if self.slug == "tehran" else f"basemap_{self.slug}")

    @property
    def borders_raw_dir(self):
        return paths.OSM_RAW / ("boundaries" if self.slug == "tehran" else f"boundaries_{self.slug}")

    @property
    def roads_path(self):
        return paths.ANDROID_APP / "src" / "main" / "assets" / self.roads_asset

    @property
    def borders_path(self):
        return paths.ANDROID_APP / "src" / "main" / "assets" / self.borders_asset


TEHRAN = City("tehran", "تهران و کرج", ("متروی تهران", "متروی کرج", "تندروی تهران"), 35.7, 51.4,
              (35.38, 50.68, 35.99, 51.65), "map/tehran.bin", "map/boundaries.bin",
              provinces=("tehran", "alborz", "تهران", "البرز"))
MASHHAD = City("mashhad", "مشهد", ("متروی مشهد",), 36.30, 59.58, (36.17, 59.38, 36.43, 59.76),
               "map/mashhad.bin", "map/mashhad_borders.bin", towns="مشهد")
ISFAHAN = City("isfahan", "اصفهان", ("متروی اصفهان",), 32.66, 51.66, (32.55, 51.54, 32.78, 51.78),
               "map/isfahan.bin", "map/isfahan_borders.bin", towns="اصفهان")
SHIRAZ = City("shiraz", "شیراز", ("متروی شیراز",), 29.62, 52.52, (29.50, 52.38, 29.74, 52.66),
              "map/shiraz.bin", "map/shiraz_borders.bin", towns="شیراز")
TABRIZ = City("tabriz", "تبریز", ("متروی تبریز",), 38.05, 46.29, (37.97, 46.14, 38.13, 46.44),
              "map/tabriz.bin", "map/tabriz_borders.bin", towns="تبریز")

ALL = (TEHRAN, MASHHAD, ISFAHAN, SHIRAZ, TABRIZ)
BY_SLUG = {c.slug: c for c in ALL}


def of(slug: str) -> City:
    try:
        return BY_SLUG[slug]
    except KeyError:
        raise SystemExit(f"unknown city {slug!r}: one of {', '.join(BY_SLUG)}")

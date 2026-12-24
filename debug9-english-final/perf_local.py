"""Median local timings for map unpack and English coverage checks. Not a phone measurement."""
from __future__ import annotations

import statistics
import sys
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "tools"))
from metro_tools.basemap import unpack_places  # noqa: E402

MAPS = ROOT / "android/app/src/main/assets/map"
CITIES = ("tehran", "mashhad", "isfahan", "shiraz", "tabriz")


def median_ms(fn, repeats=9):
    samples = []
    for _ in range(repeats):
        start = time.perf_counter()
        fn()
        samples.append((time.perf_counter() - start) * 1000)
    return statistics.median(samples), min(samples), max(samples)


def main() -> None:
    def unpack_all():
        for city in CITIES:
            unpack_places(MAPS / f"{city}.bin")

    med, lo, hi = median_ms(unpack_all)
    print(f"unpack five maps median_ms {med:.1f} min {lo:.1f} max {hi:.1f}")
    tehran = MAPS / "tehran.bin"
    med, lo, hi = median_ms(lambda: unpack_places(tehran))
    print(f"unpack tehran median_ms {med:.1f} min {lo:.1f} max {hi:.1f}")


if __name__ == "__main__":
    main()

"""Wait for the live map to draw after a Debug install, then capture it."""
from __future__ import annotations

import time

from phone_qa import focus_ok, launch, shot, texts


def capture(package: str, tag: str) -> None:
    launch(package)
    if not focus_ok(package):
        raise SystemExit(f"{package} is not top")
    for i in range(8):
        time.sleep(1.5)
        shot(package, f"{tag}-wait-{i}.png")
        print(tag, i, texts()[:8])


def main() -> None:
    capture("ir.metromax.debug", "map-user")
    capture("ir.metromax.admin.debug", "map-admin")
    print("done")


if __name__ == "__main__":
    main()

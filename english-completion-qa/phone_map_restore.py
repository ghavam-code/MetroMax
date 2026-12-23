"""Wait for the restored Persian live maps to finish drawing, then screenshot."""
from __future__ import annotations

import time

from phone_qa import focus_ok, launch, shot, texts

USER = "ir.metromax.debug"
ADMIN = "ir.metromax.admin.debug"


def capture(package: str, name: str) -> None:
    launch(package)
    if not focus_ok(package):
        raise SystemExit(package + " is not top")
    time.sleep(6.0)
    if not focus_ok(package):
        raise SystemExit(package + " left the screen")
    shot(package, name)
    print(name, texts()[:12])


def main() -> None:
    capture(USER, "48-user-fa-live-wait.png")
    capture(ADMIN, "49-admin-fa-live-wait.png")
    print("done")


if __name__ == "__main__":
    main()

"""Run a short phone QA sequence. Temporary, not for Git."""
import sys
import time

import _phone_qa as q


def layers():
    q.tap(58, 1474, 0.35)


def close_panel():
    q.tap(620, 420, 0.45)


if __name__ == "__main__":
    step = sys.argv[1]
    if step == "fit":
        layers()
        q.tap(239, 855, 1.0)
        close_panel()
        q.shot("11-en-dark-fit-network.png")
    elif step == "schematic":
        layers()
        q.tap(187, 1191, 1.3)
        close_panel()
        q.shot(sys.argv[2] if len(sys.argv) > 2 else "12-en-dark-schematic.png")
    elif step == "geo":
        layers()
        q.tap(187, 1191, 1.3)
        close_panel()
        q.shot(sys.argv[2] if len(sys.argv) > 2 else "13-en-dark-geo.png")
    elif step == "menu":
        q.tap(48, 129, 0.8)
        q.print_nodes()
        q.shot(sys.argv[2] if len(sys.argv) > 2 else "menu.png")
    elif step == "close":
        close_panel()
    else:
        raise SystemExit("fit|schematic|geo|menu|close")
    time.sleep(0.1)

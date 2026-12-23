"""After the final Debug install, confirm both editions are still Persian, Tehran, 1.1.156."""
from __future__ import annotations

import subprocess
import time

from phone_qa import ADB, SERIAL, focus_ok, launch, shot, texts
from phone_qa_rest import ADMIN, USER, wait_live


def version(package: str) -> str:
    out = subprocess.check_output(
        [ADB, "-s", SERIAL, "shell", "dumpsys", "package", package],
        text=True,
        encoding="utf-8",
        errors="replace",
    )
    name = code = ""
    for line in out.splitlines():
        line = line.strip()
        if line.startswith("versionName="):
            name = line.split("=", 1)[1]
        if line.startswith("versionCode="):
            code = line.split("=", 1)[1].split()[0]
    return f"{package}: {name} ({code})"


def check(package: str, live_name: str) -> None:
    launch(package)
    wait_live(package)
    time.sleep(4.0)
    if not focus_ok(package):
        raise SystemExit(package + " is not top")
    shot(package, live_name)
    have = texts()
    print(live_name, have[:12])
    if "زنده" not in have or "Live" in have:
        raise RuntimeError(package + " is not Persian after install: " + str(have[:12]))


def main() -> None:
    print(version(USER))
    print(version(ADMIN))
    check(USER, "50-user-fa-after-reinstall.png")
    check(ADMIN, "51-admin-fa-after-reinstall.png")
    print("done")


if __name__ == "__main__":
    main()

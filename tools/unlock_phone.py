"""Unlock the owner's connected phone with the saved 3x3 pattern.

The pattern itself stays in a git-ignored file next to this script. The script
never prints the pattern, never takes a screenshot, and never changes lock
settings. Use it only on the owner's phone during an authorized device test.
"""
from __future__ import annotations

import argparse
import os
import re
import subprocess
import sys
import tempfile
import time
from pathlib import Path

DEFAULT_ADB = Path(r"D:\DevTools\Android\sdk\platform-tools\adb.exe")
PATTERN_FILE = Path(__file__).with_name("phone-unlock.pattern")
PATTERN_VIEW = re.compile(
    r'resource-id="[^"]*lockPatternView"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"'
    r'|bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"[^>]*resource-id="[^"]*lockPatternView"'
)
CELL_STEPS = 8
WAKE_WAIT_S = 1.0
UI_WAIT_S = 0.8
REMOTE_DRAW = "/data/local/tmp/metromax-draw-pattern.sh"


def parse_pattern(text: str) -> list[int]:
    """Read cells 1..9 from a line such as 1-2-3-6-9. Reject repeats and jumps."""
    cells = [int(part) for part in re.findall(r"[1-9]", text)]
    if len(cells) < 4:
        raise ValueError("pattern needs at least four cells")
    if len(set(cells)) != len(cells):
        raise ValueError("pattern cells must be unique")
    visited: set[int] = set()
    for previous, current in zip(cells, cells[1:]):
        visited.add(previous)
        if not hop_allowed(previous, current, visited):
            raise ValueError("pattern skips a cell that is still free")
    return cells


def hop_allowed(start: int, end: int, visited: set[int]) -> bool:
    """Android inserts the middle cell of a knight-or-longer hop unless it was already used."""
    sr, sc = divmod(start - 1, 3)
    er, ec = divmod(end - 1, 3)
    dr, dc = er - sr, ec - sc
    if dr == 0 and dc == 0:
        return False
    if dr % 2 == 0 and dc % 2 == 0 and (abs(dr) == 2 or abs(dc) == 2):
        middle = (sr + dr // 2) * 3 + (sc + dc // 2) + 1
        return middle in visited
    return True


def cell_center(bounds: tuple[int, int, int, int], cell: int) -> tuple[int, int]:
    """Centre of one pattern cell inside the lockPatternView square."""
    left, top, right, bottom = bounds
    width, height = right - left, bottom - top
    if width < 90 or height < 90:
        raise ValueError("pattern view is too small")
    row, col = divmod(cell - 1, 3)
    x = left + int((col + 0.5) * width / 3)
    y = top + int((row + 0.5) * height / 3)
    return x, y


def pattern_bounds(dump: str) -> tuple[int, int, int, int] | None:
    match = PATTERN_VIEW.search(dump)
    if not match:
        return None
    values = [group for group in match.groups() if group is not None]
    return tuple(int(value) for value in values)  # type: ignore[return-value]


def gesture_points(bounds: tuple[int, int, int, int], cells: list[int]) -> list[tuple[int, int]]:
    """A continuous finger path through the cell centres, including in-between samples."""
    centres = [cell_center(bounds, cell) for cell in cells]
    points = [centres[0]]
    for (x0, y0), (x1, y1) in zip(centres, centres[1:]):
        for step in range(1, CELL_STEPS + 1):
            points.append((
                x0 + (x1 - x0) * step // CELL_STEPS,
                y0 + (y1 - y0) * step // CELL_STEPS,
            ))
    return points


class Phone:
    def __init__(self, adb: str, serial: str):
        self.adb = adb
        self.serial = serial
        self.env = dict(os.environ, MSYS_NO_PATHCONV="1")

    def run(self, *args: str, check: bool = True) -> str:
        result = subprocess.run(
            [self.adb, "-s", self.serial, *args],
            capture_output=True,
            env=self.env,
            text=True,
            encoding="utf-8",
            errors="replace",
        )
        if check and result.returncode != 0:
            raise RuntimeError(result.stderr.strip() or result.stdout.strip() or "adb failed")
        return result.stdout

    def shell(self, *args: str, check: bool = True) -> str:
        return self.run("shell", *args, check=check)

    def keyguard_showing(self) -> bool:
        dump = self.shell("dumpsys", "window")
        match = re.search(r"isKeyguardShowing=(true|false)", dump)
        if match:
            return match.group(1) == "true"
        return "mDreamingLockscreen=true" in dump

    def awake(self) -> bool:
        return "mWakefulness=Awake" in self.shell("dumpsys", "power")

    def wake(self) -> None:
        if not self.awake():
            self.shell("input", "keyevent", "KEYCODE_WAKEUP")
            time.sleep(WAKE_WAIT_S)
        if not self.awake():
            self.shell("input", "keyevent", "KEYCODE_MENU")
            time.sleep(WAKE_WAIT_S)

    def screen_size(self) -> tuple[int, int]:
        match = re.search(r"(\d+)x(\d+)", self.shell("wm", "size"))
        if not match:
            raise RuntimeError("screen size unavailable")
        return int(match.group(1)), int(match.group(2))

    def ui_dump(self) -> str:
        remote = "/sdcard/metromax-unlock.xml"
        local = Path(tempfile.gettempdir()) / "metromax-unlock.xml"
        last = ""
        for _ in range(3):
            self.shell("uiautomator", "dump", remote)
            self.run("pull", remote, str(local))
            last = local.read_text(encoding="utf-8")
            if "lockPatternView" in last or "keyguard" in last or "swipe up" in last.lower():
                break
            time.sleep(0.4)
        self.shell("rm", "-f", remote, check=False)
        local.unlink(missing_ok=True)
        return last

    def swipe_up(self) -> None:
        width, height = self.screen_size()
        x = width // 2
        self.shell("input", "swipe", str(x), str(int(height * 0.87)), str(x), str(int(height * 0.35)), "280")
        time.sleep(UI_WAIT_S)

    def draw(self, points: list[tuple[int, int]]) -> None:
        """Draw in one on-device shell so the keyguard sees a single continuous finger."""
        local = Path(tempfile.gettempdir()) / "metromax-draw-pattern.sh"
        lines = [f"input motionevent DOWN {points[0][0]} {points[0][1]}"]
        lines.extend(f"input motionevent MOVE {x} {y}" for x, y in points[1:])
        lines.append(f"input motionevent UP {points[-1][0]} {points[-1][1]}")
        local.write_text("\n".join(lines) + "\n", encoding="ascii")
        try:
            self.run("push", str(local), REMOTE_DRAW)
            self.shell("sh", REMOTE_DRAW)
        finally:
            local.unlink(missing_ok=True)
            self.shell("rm", "-f", REMOTE_DRAW, check=False)
        time.sleep(UI_WAIT_S)


def select_serial(adb: str, requested: str | None) -> str:
    listing = subprocess.run([adb, "devices"], capture_output=True, text=True, encoding="utf-8", errors="replace")
    devices = {
        fields[0]: fields[1]
        for line in listing.stdout.splitlines()[1:]
        if len(fields := line.split()) >= 2
    }
    if requested:
        if devices.get(requested) != "device":
            raise SystemExit("دستگاه خواسته‌شده آنلاین و مجاز نیست.")
        return requested
    phones = [serial for serial, state in devices.items() if state == "device" and not serial.startswith("emulator-")]
    if len(phones) != 1:
        raise SystemExit("یک گوشی مجاز وصل کنید یا --serial بدهید.")
    return phones[0]


def load_pattern(path: Path) -> list[int]:
    if not path.is_file():
        raise SystemExit(f"فایل الگوی محلی پیدا نشد: {path.name}")
    return parse_pattern(path.read_text(encoding="utf-8"))


def unlock(phone: Phone, cells: list[int]) -> str:
    phone.wake()
    if not phone.keyguard_showing():
        return "already-unlocked"
    dump = phone.ui_dump()
    bounds = pattern_bounds(dump)
    if bounds is None:
        phone.swipe_up()
        dump = phone.ui_dump()
        bounds = pattern_bounds(dump)
    if bounds is None:
        raise SystemExit("صفحهٔ الگو دیده نشد.")
    phone.draw(gesture_points(bounds, cells))
    if phone.keyguard_showing():
        raise SystemExit("قفل باز نشد.")
    return "unlocked"


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial")
    parser.add_argument("--adb", default=str(DEFAULT_ADB if DEFAULT_ADB.is_file() else "adb"))
    parser.add_argument("--pattern-file", type=Path, default=PATTERN_FILE)
    args = parser.parse_args()
    serial = select_serial(args.adb, args.serial)
    result = unlock(Phone(args.adb, serial), load_pattern(args.pattern_file))
    print(result)


if __name__ == "__main__":
    try:
        main()
    except KeyboardInterrupt:
        sys.exit(130)

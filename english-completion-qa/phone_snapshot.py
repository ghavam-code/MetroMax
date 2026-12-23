"""Read the phone's MetroMax language, theme and city without printing the serial."""
from __future__ import annotations

import subprocess
from pathlib import Path

ADB = r"D:\DevTools\Android\sdk\platform-tools\adb.exe"
OUT = Path(__file__).resolve().parent / "phone" / "before.txt"


def devices() -> list[str]:
    out = subprocess.check_output([ADB, "devices"], text=True)
    found = []
    for line in out.splitlines()[1:]:
        parts = line.split()
        if len(parts) >= 2 and parts[1] == "device" and not parts[0].startswith("emulator-"):
            found.append(parts[0])
    return found


def adb(serial: str, *args: str) -> str:
    return subprocess.check_output([ADB, "-s", serial, *args], text=True, stderr=subprocess.STDOUT)


def package_info(serial: str, package: str) -> str:
    try:
        dump = adb(serial, "shell", "dumpsys", "package", package)
    except subprocess.CalledProcessError as e:
        return f"{package}: missing ({e.output.strip()[:80]})"
    version = next((line.strip() for line in dump.splitlines() if "versionName=" in line), "?")
    code = next((line.strip() for line in dump.splitlines() if "versionCode=" in line), "?")
    return f"{package}: {version} {code}"


def prefs(serial: str, package: str) -> str:
    chunks = []
    for name in ("locale_apply.xml",):
        try:
            chunks.append(adb(serial, "shell", "run-as", package, "cat", f"shared_prefs/{name}"))
        except subprocess.CalledProcessError:
            chunks.append(f"{name}: unreadable")
    try:
        listing = adb(serial, "shell", "run-as", package, "ls", "files/datastore")
        chunks.append("datastore: " + listing.replace("\n", " "))
    except subprocess.CalledProcessError:
        chunks.append("datastore: unreadable")
    return "\n".join(chunks)


def main() -> None:
    phones = devices()
    if len(phones) != 1:
        raise SystemExit(f"expected one phone, found {len(phones)}")
    serial = phones[0]
    lines = [
        package_info(serial, "ir.metromax.debug"),
        package_info(serial, "ir.metromax.admin.debug"),
        package_info(serial, "ir.metromax"),
        package_info(serial, "ir.metromax.admin"),
        "user debug prefs:",
        prefs(serial, "ir.metromax.debug"),
        "admin debug prefs:",
        prefs(serial, "ir.metromax.admin.debug"),
        "focus:",
        adb(serial, "shell", "dumpsys", "window").split("mCurrentFocus=")[-1].splitlines()[0],
    ]
    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text("\n".join(lines), encoding="utf-8")
    print(OUT.read_text(encoding="utf-8"))


if __name__ == "__main__":
    main()

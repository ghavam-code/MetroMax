"""Build the review ZIP under 20 MiB. Temporary helper, not for Git."""
import os
import zipfile

ROOT = r"D:\ALL_Code\26_Mobile_APP_Metro\work\final-map-qa"
ZIP = r"D:\ALL_Code\26_Mobile_APP_Metro\work\final-map-qa.zip"
SHOT = os.path.join(ROOT, "screenshots")

KEEP = [
    "REPORT.md",
    "SUMMARY.md",
    "ACCEPTANCE.md",
    "GOLDEN_IMAGE.md",
    "TEST_RESULTS.md",
    "PERFORMANCE.md",
]

SHOTS = [
    "before/phone-launch.png",
    "before/phone-fa-zoom.png",
    "before/phone-fa-left-edge.png",
    "before/phone-fa-right-edge.png",
    "before/phone-en-overview.png",
    "before/phone-en-zoom.png",
    "before/phone-en-left-edge.png",
    "before/phone-en-right-edge.png",
    "before/phone-fa-schematic.png",
    "golden-diff/mapvisual/geographic_opening.png",
    "golden-diff/mapvisual/geographic_opening_diff.png",
    "golden-diff/mapvisual/geographic_focus_interchange.png",
    "golden-diff/mapvisual/geographic_focus_interchange_diff.png",
    "golden-diff/mapvisual/geographic_way_and_destination.png",
    "golden-diff/mapvisual/geographic_way_and_destination_diff.png",
    "golden-diff/mapvisual/schematic_opening.png",
    "golden-diff/mapvisual/schematic_opening_diff.png",
    "emulator/after-clipfix-hashtgerd-edge3.png",
    "emulator/after-10-leave-return.png",
    "emulator/repro-ahang-map-after-10.png",
    "emulator/repro-mixed-map-after-10-visible.png",
    "physical-device/01-user-launch.png",
    "physical-device/07-en-dark-left-edge.png",
    "physical-device/08-en-dark-right-edge.png",
    "physical-device/13-en-dark-schematic-tajrish-map.png",
    "physical-device/26-fa-dark-left-edge.png",
    "physical-device/27-fa-dark-right-edge.png",
    "physical-device/35-fa-schematic-left.png",
    "physical-device/36-fa-schematic-right.png",
    "physical-device/39-fa-corner-left.png",
    "physical-device/42-fa-corner-bottom.png",
    "physical-device/52-fa-light-left-edge.png",
    "physical-device/53-fa-light-right-edge.png",
    "physical-device/72-fa-light-no-panel.png",
    "physical-device/84-en-light-brt-left.png",
    "physical-device/85-en-light-brt-right.png",
    "physical-device/86-en-dark-from-map.png",
    "physical-device/87-en-light-from-map.png",
    "physical-device/94-en-trip-ahang-after-10-scrolls.png",
    "physical-device/96-en-trip-return.png",
    "physical-device/98-en-trip-beheshti-way.png",
    "physical-device/103-en-trip-azadi-after-10-scrolls.png",
    "physical-device/104-admin-launch.png",
    "physical-device/105-user-force-stop-relaunch.png",
    "physical-device/106-owner-restore-fa-dark.png",
    "physical-device/long-en-left-edge.png",
    "physical-device/long-en-right-edge2.png",
    "physical-device/crops/schematic-left-edge-strip.png",
    "physical-device/crops/gps-name-bottom.png",
    "physical-device/crops/schematic-collision.png",
]


def main():
    missing = []
    files = []
    for name in KEEP:
        path = os.path.join(ROOT, name)
        if not os.path.isfile(path):
            missing.append(name)
        else:
            files.append((path, name))
    for rel in SHOTS:
        path = os.path.join(SHOT, rel.replace("/", os.sep))
        if not os.path.isfile(path):
            missing.append(rel)
        else:
            files.append((path, "screenshots/" + rel.replace("\\", "/")))
    if missing:
        raise SystemExit("MISSING\n" + "\n".join(missing))
    if os.path.exists(ZIP):
        os.remove(ZIP)
    with zipfile.ZipFile(ZIP, "w", compression=zipfile.ZIP_DEFLATED) as zf:
        for path, arc in files:
            zf.write(path, arc)
    size = os.path.getsize(ZIP)
    print("files", len(files))
    print("bytes", size)
    print("mib", round(size / (1024 * 1024), 2))
    if size > 20 * 1024 * 1024:
        raise SystemExit("ZIP too large")


if __name__ == "__main__":
    main()

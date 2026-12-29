"""Read only cached public settings from a selected Debug install. Never print the snapshot."""
import argparse
from datetime import datetime, timezone
import json
import subprocess
from xml.etree import ElementTree


def inspect(serial, package):
    """Report only receipt time and the single numeric switch for this edition."""
    data = subprocess.run(["adb", "-s", serial, "exec-out", "run-as", package, "cat",
                           "shared_prefs/base_settings.xml"], capture_output=True, timeout=15, check=True)
    root = ElementTree.fromstring(data.stdout)
    rows = json.loads(root.find("string[@name='rows']").text)
    values = [row.get("int_value") for row in rows["settings"] if row.get("name") == "firebase_reports"]
    timestamp = int(root.find("long[@name='fetched_at']").get("value"))
    valid = len(values) == 1 and type(values[0]) is int and values[0] in (0, 1)
    print(package, datetime.fromtimestamp(timestamp / 1000, timezone.utc).isoformat(),
          "firebase_reports", values[0] if valid else "missing or invalid")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True)
    args = parser.parse_args()
    for pkg in ("ir.metromax.debug", "ir.metromax.admin.debug"):
        try:
            inspect(args.serial, pkg)
        except (ValueError, KeyError, TypeError, AttributeError, ElementTree.ParseError,
                subprocess.SubprocessError) as error:
            print(pkg, "unavailable", type(error).__name__)

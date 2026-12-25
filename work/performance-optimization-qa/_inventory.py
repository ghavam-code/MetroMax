"""Record device, packages and owner settings before measurements. No serial in the report file."""
import os
import re
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import _device as d

OUT = os.path.join(d.ROOT, "benchmarks", "raw", "device-inventory.txt")
os.makedirs(os.path.dirname(OUT), exist_ok=True)

lines = []


def add(title, text):
    lines.append("== " + title + " ==")
    lines.append(text.strip())
    lines.append("")


add("model", d.sh("getprop", "ro.product.model"))
add("device", d.sh("getprop", "ro.product.device"))
add("android", d.sh("getprop", "ro.build.version.release") + " sdk " + d.sh("getprop", "ro.build.version.sdk"))
add("wm size", d.sh("wm", "size"))
add("wm density", d.sh("wm", "density"))
add("refresh", d.sh("dumpsys", "display")[:4000])
add("battery", d.sh("dumpsys", "battery"))
add("thermal", d.sh("dumpsys", "thermalservice")[:2500])
add("font_scale", d.sh("settings", "get", "system", "font_scale"))
add("night", d.sh("cmd", "uimode", "night"))
add("locale", d.sh("getprop", "persist.sys.locale") + " " + d.sh("settings", "get", "system", "system_locales"))
add("animator", d.sh("settings", "get", "global", "animator_duration_scale"))
add("top", d.top())

for pkg in (
    "ir.metromax.debug",
    "ir.metromax.admin.debug",
    "ir.metromax",
    "ir.metromax.admin",
):
    dump = d.sh("dumpsys", "package", pkg)
    ver = re.search(r"versionName=(\S+)", dump)
    code = re.search(r"versionCode=(\d+)", dump)
    add(pkg, f"versionName={ver.group(1) if ver else 'ABSENT'} versionCode={code.group(1) if code else '-'}")

text = "\n".join(lines)
# Drop the hardware serial if dumpsys echoed it.
text = text.replace(d.SERIAL, "[phone]")
open(OUT, "w", encoding="utf-8").write(text)
print(text[:2500])
print("WROTE", OUT)

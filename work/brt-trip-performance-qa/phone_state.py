# -*- coding: utf-8 -*-
"""Read restorable phone settings. Writes only to private local files."""
import os
import subprocess

ADB = r"D:\DevTools\Android\sdk\platform-tools\adb.exe"
SERIAL = "A9SSBB4B12109658"
ROOT = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(ROOT, "private-phone-state.txt")
ENV = dict(os.environ, PYTHONIOENCODING="utf-8")


def adb(*args):
    return subprocess.run([ADB, "-s", SERIAL, *args], capture_output=True, env=ENV)


def sh(*args):
    return adb("shell", *args).stdout.decode("utf-8", "replace")


def main():
    lines = []
    for pkg in ("ir.metromax.debug", "ir.metromax.admin.debug"):
        dump = sh("dumpsys", "package", pkg)
        version = [ln.strip() for ln in dump.splitlines() if "versionName" in ln or "versionCode" in ln][:4]
        lines.append(pkg)
        lines.extend(version)
        locale = adb("shell", "run-as", pkg, "cat", "shared_prefs/locale_apply.xml")
        lines.append(locale.stdout.decode("utf-8", "replace").strip() or locale.stderr.decode("utf-8", "replace"))
    loc = sh("dumpsys", "location")
    for ln in loc.splitlines():
        if "Location Setting" in ln:
            lines.append(ln.strip())
            break
    top = ""
    for ln in sh("dumpsys", "activity", "activities").splitlines():
        if "topResumedActivity" in ln:
            top = ln.strip()
            break
    lines.append(top)
    open(OUT, "w", encoding="utf-8").write("\n".join(lines) + "\n")
    print("WROTE private state")


if __name__ == "__main__":
    main()

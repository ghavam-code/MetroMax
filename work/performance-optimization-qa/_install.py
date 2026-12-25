"""Install Debug APKs with replace, keeping app data. Never touches Release."""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import _device as d

ROOT = r"D:\ALL_Code\26_Mobile_APP_Metro\android\app\build\outputs\apk"
pairs = [
    ("user", os.path.join(ROOT, r"user\debug\app-user-debug.apk"), "ir.metromax.debug"),
    ("admin", os.path.join(ROOT, r"admin\debug\app-admin-debug.apk"), "ir.metromax.admin.debug"),
]
which = sys.argv[1] if len(sys.argv) > 1 else "both"
for name, apk, pkg in pairs:
    if which not in ("both", name):
        continue
    print("INSTALL", name, os.path.getsize(apk))
    result = d.adb("install", "-r", "-t", apk)
    print(result.stdout.decode("utf-8", "replace"))
    print(result.stderr.decode("utf-8", "replace"))
    if result.returncode != 0:
        raise SystemExit("install failed " + name)
    dump = d.sh("dumpsys", "package", pkg)
    print(pkg, [line.strip() for line in dump.splitlines() if "versionName" in line or "versionCode" in line][:4])

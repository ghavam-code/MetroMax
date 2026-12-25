"""List the largest zip entries in the current APKs."""
import os
import zipfile

ROOT = r"D:\ALL_Code\26_Mobile_APP_Metro"
APKS = [
    os.path.join(ROOT, r"android\app\build\outputs\apk\user\debug\app-user-debug.apk"),
    os.path.join(ROOT, r"android\app\build\outputs\apk\user\release\app-user-release-unsigned.apk"),
]
OUT = os.path.join(ROOT, r"work\performance-optimization-qa\benchmarks\before\apk-largest.txt")
lines = []
for path in APKS:
    lines.append("== " + os.path.basename(path) + " ==")
    rows = []
    with zipfile.ZipFile(path) as zf:
        for info in zf.infolist():
            rows.append((info.compress_size, info.file_size, info.filename))
    rows.sort(reverse=True)
    for compressed, raw, name in rows[:40]:
        lines.append(f"{compressed:10d} raw {raw:10d} {name}")
    lines.append("")
text = "\n".join(lines)
open(OUT, "w", encoding="utf-8").write(text)
print(text)

# -*- coding: utf-8 -*-
"""Print local APK and new voice sizes. No device serial."""
import os

ROOT = r"D:\ALL_Code\26_Mobile_APP_Metro"
APKS = [
    r"android\app\build\outputs\apk\user\debug\app-user-debug.apk",
    r"android\app\build\outputs\apk\admin\debug\app-admin-debug.apk",
    r"android\app\build\outputs\apk\user\release\app-user-release-unsigned.apk",
    r"android\app\build\outputs\apk\admin\release\app-admin-release-unsigned.apk",
]
for rel in APKS:
    path = os.path.join(ROOT, rel)
    if os.path.exists(path):
        st = os.stat(path)
        print(st.st_size, int(st.st_mtime), rel)
    else:
        print("MISSING", rel)

raw = os.path.join(ROOT, r"android\app\src\main\assets\voice")
voices = [f for f in os.listdir(raw) if f.endswith(".mp3")]
total = sum(os.path.getsize(os.path.join(raw, f)) for f in voices)
brt = [f for f in voices if f.startswith("s5")]
print("voices", len(voices), total)
print("s5xxx", len(brt), sum(os.path.getsize(os.path.join(raw, f)) for f in brt))
for name in ("p_walk.mp3", "p_towards.mp3"):
    print(name, os.path.getsize(os.path.join(raw, name)))

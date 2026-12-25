# -*- coding: utf-8 -*-
import subprocess
import phone_qa as q

apk = r"D:\ALL_Code\26_Mobile_APP_Metro\android\app\build\outputs\apk\user\debug\app-user-debug.apk"
result = subprocess.run([q.ADB, "-s", q.SERIAL, "install", "-r", apk], capture_output=True)
print(result.returncode, result.stdout.decode("utf-8", "replace").strip())
if result.returncode != 0:
    print(result.stderr.decode("utf-8", "replace"))
    raise SystemExit(result.returncode)

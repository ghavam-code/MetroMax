"""Clear the focused field and type ASCII text."""
import subprocess
import sys

ADB = r"D:\DevTools\Android\sdk\platform-tools\adb.exe"
SERIAL = "A9SSBB4B12109658"
text = sys.argv[1]
subprocess.check_call([ADB, "-s", SERIAL, "shell", "input", "keyevent", "KEYCODE_MOVE_END"])
for _ in range(40):
    subprocess.check_call([ADB, "-s", SERIAL, "shell", "input", "keyevent", "KEYCODE_DEL"])
subprocess.check_call([ADB, "-s", SERIAL, "shell", "input", "text", text])
print("typed", text)

# -*- coding: utf-8 -*-
"""Count MetroMax crash lines in logcat. Serial stays local."""
import phone_qa as q

text = q.adb("logcat", "-d", "-t", "400").stdout.decode("utf-8", "replace")
fatal = [line for line in text.splitlines() if "FATAL EXCEPTION" in line or "AndroidRuntime" in line]
metro = [line for line in fatal if "metromax" in line.lower() or "ir.metromax" in line]
print("fatal_lines", len(fatal))
print("metromax_fatal", len(metro))
for line in metro[:8]:
    print(line[:200])

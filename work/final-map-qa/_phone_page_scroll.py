"""Scroll the trip page from the left edge so the way map is not panned. Temporary helper."""
import sys
import time

sys.path.insert(0, r"D:\ALL_Code\26_Mobile_APP_Metro\work\final-map-qa")
from _phone_qa import swipe

cycles = int(sys.argv[1]) if len(sys.argv) > 1 else 10
for i in range(cycles):
    swipe(40, 1400, 40, 400, 280)
    time.sleep(0.25)
    swipe(40, 500, 40, 1400, 280)
    time.sleep(0.35)
    print("cycle", i + 1)

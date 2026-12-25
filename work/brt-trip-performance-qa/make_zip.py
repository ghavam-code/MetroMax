# -*- coding: utf-8 -*-
"""Zip shareable QA reports. Exclude serials, private dumps, APKs and secrets."""
import os
import zipfile

ROOT = r"D:\ALL_Code\26_Mobile_APP_Metro\work\brt-trip-performance-qa"
DEST = r"D:\ALL_Code\26_Mobile_APP_Metro\work\brt-trip-performance-qa.zip"
SKIP_NAMES = {
    "private-uidump.xml",
    "phone_qa.py",
    "phone_install.py",
    "phone_install_user.py",
    "phone_start.py",
    "phone_state.py",
    "phone_tap_xy.py",
    "phone_swipe.py",
    "phone_layers.py",
    "phone_life.py",
    "phone_wake.py",
    "phone_power.py",
    "bench.py",
    "long_bench.py",
    "run_bench.py",
    "run_fit_bench.py",
    "memory_cycles.py",
    "crash_check.py",
    "inspect_phone_map.py",
    "emu_qa.py",
    "emu_labels.py",
    "emu_shot.py",
    "run_emulator_tests.py",
    "run_emulator_retry.py",
    "run_layout_audit.py",
    "wait_emulator.py",
}
SKIP_PREFIX = ("private-",)
SKIP_SUFFIX = (".apk", ".xml")

count = 0
with zipfile.ZipFile(DEST, "w", zipfile.ZIP_DEFLATED) as zf:
    for dirpath, dirnames, filenames in os.walk(ROOT):
        dirnames[:] = [d for d in dirnames if not d.startswith("private")]
        for name in filenames:
            if name in SKIP_NAMES or name.startswith(SKIP_PREFIX) or name.endswith(SKIP_SUFFIX):
                continue
            if "origin" in name.lower():
                continue
            path = os.path.join(dirpath, name)
            rel = os.path.relpath(path, os.path.dirname(ROOT))
            zf.write(path, rel.replace("\\", "/"))
            count += 1
print("files", count, "zip", os.path.getsize(DEST))

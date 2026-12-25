# -*- coding: utf-8 -*-
"""Sum JVM unit-test XML results."""
import glob
import os
import xml.etree.ElementTree as ET

ROOT = r"D:\ALL_Code\26_Mobile_APP_Metro\android\app\build\test-results"
for name in ("testUserDebugUnitTest", "testAdminDebugUnitTest"):
    tests = fails = errors = skips = 0
    failed = []
    skipped = []
    for path in glob.glob(os.path.join(ROOT, name, "TEST-*.xml")):
        root = ET.parse(path).getroot()
        tests += int(root.attrib.get("tests", 0))
        fails += int(root.attrib.get("failures", 0))
        errors += int(root.attrib.get("errors", 0))
        skips += int(root.attrib.get("skipped", 0))
        for case in root.findall("testcase"):
            label = case.attrib.get("classname", "") + "." + case.attrib.get("name", "")
            if case.find("failure") is not None or case.find("error") is not None:
                failed.append(label)
            if case.find("skipped") is not None:
                skipped.append(label)
    print(name, "tests", tests, "fail", fails, "error", errors, "skip", skips)
    for item in failed:
        print(" FAIL", item)
    for item in skipped:
        print(" SKIP", item)

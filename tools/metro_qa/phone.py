"""Read-only, operator-assisted A1/A2/A3 checks. Never store raw dumps or screen content."""
import os
import re
import shutil
import subprocess
import time
import sys
from pathlib import Path
from xml.etree import ElementTree as ET


sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import battery_phone


def binary():
    sdk = os.getenv("ANDROID_HOME") or os.getenv("ANDROID_SDK_ROOT")
    return shutil.which("adb") or (str(Path(sdk) / "platform-tools" / ("adb.exe" if os.name == "nt" else "adb")) if sdk else None)


def command(*args):
    if not binary():
        raise RuntimeError("adb unavailable")
    return subprocess.run([binary(), *args], capture_output=True, encoding="utf8",
                          errors="replace", timeout=20, check=True).stdout


def devices():
    if not binary():
        return []
    return [line.split()[0] for line in command("devices").splitlines() if line.endswith("\tdevice")]


def health(text):
    allowed = {"pid", "seconds", "dark", "gap", "written"}
    result = {}
    if "<map" in text:
        for el in ET.fromstring(text):
            key = el.get("name")
            if key in allowed and el.get("value", "").isdigit():
                result[key] = int(el.get("value"))
            if key == "status" and el.text in ("ok", "gap", "interrupted", "running"):
                result[key] = el.text
            if key == "check":
                result["diagnostic"] = el.get("value") == "true"
    return result


def live(text, package):
    active = text.split("Notification List:", 1)[-1].split("Historical notifications", 1)[0]
    return any("NotificationRecord(" in line and f"pkg={package} " in line and
               re.search(r"\bid=1\b", line) and
               ("channel=live" in line or ("channel=***" in line and "category=navigation" in line))
               for line in active.splitlines())


class Phone:
    def __init__(self, serial, edition):
        options = devices()
        if not serial and len(options) == 1:
            serial = options[0]
        if serial not in options:
            raise RuntimeError("one authorized device required")
        self.serial = serial
        self.package = "ir.metromax" + (".admin" if edition == "admin" else "") + ".debug"
        package = self.shell("dumpsys", "package", self.package)
        self.code = int(re.search(r"versionCode=(\d+)", package)[1])
        self.permission = "android.permission.POST_NOTIFICATIONS: granted=true" in package

    def shell(self, *args):
        return command("-s", self.serial, "shell", *args)

    def sample(self):
        pkg = self.package
        service = self.shell("dumpsys", "activity", "services", pkg)
        tracking = next((s for s in service.split("* ServiceRecord{") if "TrackingService" in s.split("\n")[0]), "")
        power = self.shell("dumpsys", "power")
        run = health(self.shell("run-as", pkg, "cat", "shared_prefs/RunHealth.xml"))
        mem = self.shell("dumpsys", "meminfo", pkg)
        pss = re.search(r"TOTAL PSS:\s*(\d+)", mem)
        cpu = re.search(r"([0-9.]+)%\s+\d+/" + re.escape(pkg) + r":", self.shell("dumpsys", "cpuinfo"))
        # Do not keep raw GPS/provider dumps or historical coordinates.
        totals = battery_phone.gps_totals(binary(), self.serial)
        wake = [line for line in power.splitlines() if "metromax:tracking" in line and "PARTIAL_WAKE_LOCK" in line]
        return dict(versionCode=self.code, permission=self.permission, health=run,
                    wakeLockObserved=bool(wake), gpsTotals=totals["packages"].get(pkg),
                    locationMode=totals["location_mode"] if totals["location_mode"] in ("0", "1", "2", "3") else None,
                    foreground="isForeground=true" in tracking,
                    locationType=bool(re.search(r'(?:foregroundServiceType|types?)=(?:0x)?0*8\b', tracking, re.I)),
                    asleep="mWakefulness=Asleep" in power,
                    live=live(self.shell("dumpsys", "notification"), pkg),
                    pssKB=int(pss[1]) if pss else None, cpu=float(cpu[1]) if cpu else None)


def verdict(rows, dismiss):
    if len(rows) < 2:
        return "BLOCKED"
    first, last = rows[0], rows[-1]
    if not first["foreground"] or not first["live"] or not first["permission"] or first["health"].get("status") != "running":
        return "BLOCKED"
    if dismiss and not any(not r["live"] for r in rows[1:]):
        return "NOT RUN"
    if not all(r["foreground"] for r in rows) or (not dismiss and not all(r["live"] for r in rows)):
        return "FAILED"
    a, b = first["health"], last["health"]
    if not all(k in h for h in (a, b) for k in ("seconds", "dark", "pid", "written")):
        return "BLOCKED"
    if not last["asleep"] or not all(r["locationType"] for r in rows) or a.get("diagnostic"):
        return "BLOCKED"
    ok = (b.get("status") == "running" and b["pid"] == a["pid"] and
          b["dark"] > a["dark"] and b["written"] > a["written"] and b["seconds"] > a["seconds"])
    return "PASSED" if ok else "FAILED"


def observe(phone, seconds, dismiss, save):
    print("Start a synthetic trip manually; enable notifications and verify the live card.")
    if input("Type YES when visible: ") != "YES":
        return "NOT RUN"
    rows = [phone.sample()]
    save(rows)
    if dismiss:
        if input("Swipe away only the live card. Type YES if dismissed: ") != "YES":
            return "NOT RUN"
        rows.append(phone.sample())
    print("Turn screen off now. Leave the trip running.")
    start = time.monotonic()
    for target in sorted({s for s in (5, 15, 30, 60, 300, 600, 900, 1800, seconds) if s <= seconds}):
        time.sleep(max(0, start + target - time.monotonic()))
        rows.append(dict(phone.sample(), elapsed=int(time.monotonic() - start)))
        save(rows)
    status = verdict(rows, dismiss)
    if input("Stop the trip manually, then type YES: ") != "YES":
        return "NOT RUN"
    time.sleep(5)
    final = phone.sample()
    save(rows + [dict(final, stopped=True)])
    if final["foreground"] or final["live"] or final["wakeLockObserved"] or final["health"].get("status") in ("gap", "interrupted"):
        return "FAILED"
    return status if final["health"].get("status") == "ok" else "BLOCKED"

"""Run the JVM comparison in an isolated temporary directory."""
import json
import os
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]


def replay(doc, origin, destination, alarm, edition):
    """Require fresh outputs from both passes. Gradle success alone can include a skipped test."""
    env = os.environ.copy()
    if os.name == "nt" and Path("D:/DevTools/jdk-17").is_dir():
        env["JAVA_HOME"] = "D:/DevTools/jdk-17"
    with tempfile.TemporaryDirectory(prefix="mm-ride-") as temp:
        folder = Path(temp)
        ride = folder / "ride.json"
        ride.write_text(json.dumps(doc), encoding="utf8")
        (folder / "mixed.config").write_text(f"{origin}\n{destination}\n{alarm}", encoding="ascii")
        android = ROOT / "android"
        cmd = [str(android / ("gradlew.bat" if os.name == "nt" else "gradlew")),
               "--offline", "--max-workers=1", "--no-build-cache", f"-Dmetromax.ride={ride}",
               f":app:test{edition.title()}DebugUnitTest", "--tests", "*MixedReplayTest"]
        result = subprocess.run(cmd, cwd=android, env=env, capture_output=True, timeout=900)
        if result.returncode:
            raise RuntimeError("بازپخش JVM ناموفق بود. گزارش MixedReplayTest و شناسه‌های مسیر را بررسی کنید.")
        passes = []
        for policy in ("before", "after"):
            rows = []
            for line in (folder / (policy + ".tsv")).read_text(encoding="utf8").splitlines():
                t, kind, station, name = line.split("\t", 3)
                rows.append((int(t), kind, int(station), name))
            if [r[0] for r in rows if r[1] == "scan"] != [s["t"] for s in doc["sessions"][0]["scans"]]:
                raise RuntimeError("تعداد یا ترتیب نمونه‌ها نادرست است.")
            passes.append(rows)
        return passes

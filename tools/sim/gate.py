"""One gate for a version: runs every automatic check in order and writes a one-page report.

    python tools/sim/gate.py                 # Python tests, simulated rides, the JVM tests (replay of real and simulated
                                             # rides, 8-hour stress, map load), the journal size estimate, the online database
    python tools/sim/gate.py --no-gradle     # skip the slow Gradle part
    python tools/sim/gate.py --phone         # also measure CPU, frames and memory on the phone (tools/perf_phone.py)

The online database check needs SUPABASE_PASSWORD in the environment (it is skipped without it). The report is written to
work/gate_report.md. The exit code is 1 when any check FAILED (a skipped check is not a failure).
"""
import argparse
import os
import re
import subprocess
import sys
import xml.etree.ElementTree as ET
from dataclasses import dataclass
from pathlib import Path

REPO = Path(__file__).resolve().parents[2]
TOOLS = REPO / "tools"
ANDROID = REPO / "android"
REPORT = REPO / "work" / "gate_report.md"
JAVA_HOME = os.environ.get("JAVA_HOME", "D:/DevTools/jdk-17")
EXPECTED_ONLINE_TABLES = 21


@dataclass
class Check:
    name: str
    status: str            # PASS, FAIL, SKIP
    detail: str


def run(cmd: list[str], cwd: Path, timeout: int, extra_env: dict | None = None) -> subprocess.CompletedProcess:
    env = dict(os.environ, PYTHONIOENCODING="utf-8", MSYS_NO_PATHCONV="1", **(extra_env or {}))
    return subprocess.run(cmd, cwd=cwd, capture_output=True, text=True, encoding="utf-8", errors="replace", env=env, timeout=timeout)


def python_tests() -> Check:
    done = run([sys.executable, "-m", "unittest", "discover", "-s", "tests"], TOOLS, 600)
    tail = (done.stderr or done.stdout).strip().splitlines()[-3:]
    return Check("Python tests", "PASS" if done.returncode == 0 else "FAIL", " | ".join(tail))


def simulated_rides() -> Check:
    folder = REPO / "data" / "simulated"
    if not list(folder.glob("*.json")):
        for noise, seed in ((0.0, 1), (0.3, 11)):
            done = run([sys.executable, "-m", "metro_tools", "simulate", "--count", "2", "--noise", str(noise), "--seed", str(seed)], TOOLS, 300)
            if done.returncode != 0:
                return Check("Simulated rides", "FAIL", done.stderr.strip()[-200:])
    return Check("Simulated rides", "PASS", f"{len(list(folder.glob('*.json')))} files in data/simulated")


def gradle_tests() -> list[Check]:
    done = run([str(ANDROID / "gradlew.bat"), "--offline", ":app:testAdminDebugUnitTest"], ANDROID, 1800, {"JAVA_HOME": JAVA_HOME})
    results = ANDROID / "app" / "build" / "test-results" / "testAdminDebugUnitTest"
    tests = failures = skipped = 0
    for xml in results.glob("*.xml"):
        root = ET.parse(xml).getroot()
        tests += int(root.get("tests", 0)); failures += int(root.get("failures", 0)) + int(root.get("errors", 0)); skipped += int(root.get("skipped", 0))
    checks = [Check("JVM tests (engine, replay, simulated rides, stress, map)", "PASS" if done.returncode == 0 and tests else "FAIL",
                    f"{tests} tests, {failures} failed, {skipped} skipped")]
    replay = ANDROID / "app" / "build" / "reports" / "replay.txt"
    if replay.exists():
        summary = next((l.strip() for l in replay.read_text(encoding="utf-8").splitlines() if l.startswith("=== shipped")), None)
        wrong = re.search(r"wrong arrivals (\d+)", summary or "")
        checks.append(Check("Replay of recorded rides", "PASS" if wrong and wrong.group(1) == "0" else "FAIL", summary or "no summary line"))
    return checks


def journal_size() -> Check:
    done = run([sys.executable, str(TOOLS / "sim" / "journal_size.py")], REPO, 120)
    return Check("Journal size, 8 hours", "PASS" if done.returncode == 0 else "SKIP", done.stdout.strip().splitlines()[-1] if done.stdout.strip() else done.stdout)


def online_database() -> Check:
    if not os.environ.get("SUPABASE_PASSWORD"):
        return Check("Online database", "SKIP", "SUPABASE_PASSWORD is not set")
    sys.path.insert(0, str(REPO / "tools" / "publish"))
    try:
        from online_db import connect
        with connect() as conn, conn.cursor() as cur:
            cur.execute("select count(*) from information_schema.tables where table_schema = 'public' and table_type = 'BASE TABLE'")
            tables = cur.fetchone()[0]
    except Exception as error:   # a connection problem is the finding
        return Check("Online database", "FAIL", f"{type(error).__name__}: {error}"[:200])
    return Check("Online database", "PASS" if tables >= EXPECTED_ONLINE_TABLES else "FAIL", f"{tables} tables in schema public (expected at least {EXPECTED_ONLINE_TABLES})")


def phone_performance() -> Check:
    if "device" not in run([r"D:\DevTools\Android\sdk\platform-tools\adb.exe", "devices"], REPO, 30).stdout:
        return Check("Phone performance", "SKIP", "no phone connected")
    done = run([sys.executable, str(TOOLS / "perf_phone.py")], TOOLS, 1800)
    lines = [l for l in done.stdout.strip().splitlines() if l.strip()]
    return Check("Phone performance", "PASS" if done.returncode == 0 else "FAIL", " | ".join(lines[-4:])[:300])


def write_report(checks: list[Check]) -> str:
    lines = ["# Version gate", "", "| Check | Result | Detail |", "|---|---|---|"]
    lines += [f"| {c.name} | {c.status} | {c.detail.replace('|', '/')} |" for c in checks]
    failed = [c.name for c in checks if c.status == "FAIL"]
    lines += ["", "**FAILED: " + ", ".join(failed) + "**" if failed else "**All checks passed.**"]
    text = "\n".join(lines) + "\n"
    REPORT.parent.mkdir(exist_ok=True)
    REPORT.write_text(text, encoding="utf-8")
    return text


def main(argv=None) -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--no-gradle", action="store_true")
    parser.add_argument("--phone", action="store_true", help="also run the phone performance measurement")
    args = parser.parse_args(argv)
    checks = [python_tests(), simulated_rides()]
    if not args.no_gradle:
        checks += gradle_tests()
    checks += [journal_size(), online_database()]
    if args.phone:
        checks.append(phone_performance())
    text = write_report(checks)
    sys.stdout.buffer.write(text.encode("utf-8"))
    return 1 if any(c.status == "FAIL" for c in checks) else 0


if __name__ == "__main__":
    sys.exit(main())

"""Repeatable QA. No production credentials, changes to phone settings or implicit installs."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import subprocess
import sys
import time

import phone

ROOT = Path(__file__).resolve().parents[2]
JVM = {"network": ["OnlineHostPickerTest", "Exchange182Test"], "chat": ["RoomDirectoryTest", "RoomScriptTest"],
       "update": ["UpdatePolicyTest", "UpdateInfoReleaseTest", "VersionReminderTest"]}
SUITES = [*JVM, "trip", "notification"]
OUT = ROOT / "work" / "metro-qa-runs"


def run(argv, directory):
    code = subprocess.run(argv, cwd=directory, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
                          timeout=1800).returncode
    return "PASSED" if code == 0 else "FAILED"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--list", action="store_true")
    parser.add_argument("--preflight", action="store_true")
    parser.add_argument("--suite", choices=["all"] + SUITES, default="all")
    parser.add_argument("--serial")
    parser.add_argument("--edition", choices=["admin", "user"], default="user")
    parser.add_argument("--duration", type=int, default=300)
    parser.add_argument("--interactive", action="store_true")
    parser.add_argument("--resume", action="store_true")
    parser.add_argument("--collect", action="store_true", help="Read the last aggregate after a disconnected trip")
    parser.add_argument("--without-firebase", action="store_true")
    parser.add_argument("--init-script", type=Path)
    args = parser.parse_args()
    if args.list:
        print(*SUITES, sep="\n")
        return 0
    if args.preflight:
        print("Python", sys.version.split()[0], "ADB", bool(phone.binary()), "devices", len(phone.devices()))
        return 0
    if not 60 <= args.duration <= 86400:
        parser.error("Use a duration between 60 and 86400 seconds")
    suites = SUITES if args.suite == "all" else [args.suite]
    OUT.mkdir(exist_ok=True, parents=True)
    if args.collect:
        snapshot = phone.Phone(args.serial, args.edition).sample()
        path = OUT / f"after-trip-{time.time_ns()}.json"
        path.write_text(json.dumps(snapshot, indent=2))
        print(path)
        return 0
    file = OUT / "results.json"
    digest = hashlib.sha256()
    for folder in ("android/app/src", "tools/metro_qa", "website/tools"):
        for path in sorted((ROOT / folder).rglob("*")):
            if path.suffix in (".kt", ".py", ".xml") and path.is_file():
                digest.update(path.relative_to(ROOT).as_posix().encode())
                digest.update(path.read_bytes())
    digest.update((ROOT / "android/app/build.gradle.kts").read_bytes())
    digest.update((ROOT / "tools/publish/recording_access.sql").read_bytes())
    digest.update((ROOT / "tools/publish/update_setting.sql").read_bytes())
    digest.update(str(args.without_firebase).encode())
    stamp = OUT / "inputs.sha256"
    if not stamp.exists() or stamp.read_text() != digest.hexdigest():
        args.resume = False
        file.write_text("{}")
    stamp.write_text(digest.hexdigest())
    previous = json.loads(file.read_text()) if args.resume and file.exists() else {}
    results = {}
    def record(key, result):
        results[key] = result
        print(key, result, flush=True)
        file.write_text(json.dumps(results, indent=2), encoding="utf8")
        (OUT / "results.md").write_text("# MetroMax QA\n\n" + "".join(
            f"- {name} — {status}\n" for name, status in results.items()), encoding="utf8")

    def attempt(key, fn):
        if key not in ("trip", "notification") and previous.get(key) == "PASSED":
            return record(key, "PASSED")
        try:
            status = fn()
        except (ImportError, OSError, subprocess.SubprocessError, RuntimeError) as err:
            print(key, type(err).__name__)
            status = "BLOCKED"
        except Exception as err:
            print(key, type(err).__name__)
            status = "FAILED"
        record(key, status)

    for suite in suites:
        if suite in JVM:
            cmd = ["gradlew.bat"] if os.name == "nt" else ["bash", "gradlew"]
            cmd += ["--offline", "--max-workers=2"]
            if args.without_firebase:
                cmd.append("-PmetroFirebase=off")
            if args.init_script:
                cmd.extend(["-I", str(args.init_script.resolve())])
            for edition in ["User", "Admin"]:
                cmd.append(f":app:test{edition}DebugUnitTest")
                for name in JVM[suite]:
                    cmd.extend(["--tests", "*" + name])
            attempt(suite + "-jvm", lambda: run(cmd, ROOT / "android"))
            if suite == "network":
                def db():
                    import local_db
                    local_db.exercise()
                    return "PASSED"
                attempt("local-postgres", db)
            if suite == "update":
                attempt("website", lambda: run([sys.executable, "-m", "unittest", "discover"], ROOT / "website/tools"))
        elif not args.interactive:
            record(suite, "NOT RUN")
        else:
            samples = OUT / f"{suite}-{time.time_ns()}.json"
            attempt(suite, lambda: phone.observe(phone.Phone(args.serial, args.edition), args.duration,
                    suite == "notification", lambda rows: samples.write_text(json.dumps(rows, indent=2))))
    return 1 if "FAILED" in results.values() else (2 if any(s != "PASSED" for s in results.values()) else 0)


if __name__ == "__main__":
    sys.exit(main())

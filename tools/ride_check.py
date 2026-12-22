"""One-command local comparison of mixed-trip tracking policies."""
import argparse
import json
import subprocess
import sys
from pathlib import Path
from recording_pull import pull
from recording_inspect import select, endpoints
from ride_replay import ROOT, replay
from ride_compare import compare
from ride_report import report


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    source = parser.add_mutually_exclusive_group(required=True)
    source.add_argument("--phone", action="store_true")
    source.add_argument("--file", type=Path)
    parser.add_argument("--serial")
    remote = parser.add_mutually_exclusive_group()
    remote.add_argument("--latest", action="store_true")
    remote.add_argument("--name")
    parser.add_argument("--session", type=int)
    parser.add_argument("--list", action="store_true")
    parser.add_argument("--origin", type=int)
    parser.add_argument("--destination", type=int)
    parser.add_argument("--alarm", type=int, default=1)
    parser.add_argument("--edition", choices=["user", "admin"], default="admin")
    parser.add_argument("--strict", action="store_true", help="Require one finish and no reroute/off-route")
    args = parser.parse_args()
    if args.file and (args.serial or args.name or args.latest):
        parser.error("گزینه‌های گوشی برای فایل محلی کاربرد ندارند.")
    raw = pull(args.serial, args.name) if args.phone else args.file.read_bytes()
    if args.list:
        from ride_report import clock
        for i, session in enumerate(json.loads(raw)["sessions"]):
            print(i, clock(session["started_at"]), len(session["scans"]), len(session.get("marks", [])))
        return 0
    doc = select(raw, args.session)
    session = doc["sessions"][0]
    start, end = endpoints(session)
    origin = args.origin if args.origin is not None else start
    destination = args.destination if args.destination is not None else end
    if not origin or not destination or origin == destination or args.alarm < 0:
        parser.error("مبدأ و مقصد را با --origin و --destination وارد کنید. برای فهرست جلسه‌ها --list بزنید.")
    passes = replay(doc, origin, destination, args.alarm, args.edition)
    summary = compare(session, passes, destination)
    summary.update(origin=origin, destination=destination, edition=args.edition, alarm=args.alarm)
    folder = ROOT / "work" / "ride-replay" / args.edition
    report(folder, summary, passes)
    print(json.dumps(summary, ensure_ascii=False))
    print(folder / "report.html")
    after = summary["after"]
    return int(args.strict and (not summary["arrived"] or bool(after["reroutes"] or after["alerts"])))


if __name__ == "__main__":
    try:
        sys.exit(main())
    except (OSError, RuntimeError, ValueError, KeyError, TypeError, subprocess.SubprocessError) as error:
        sys.exit(str(error) if type(error) in (RuntimeError, ValueError) else
                 "خطا در خواندن ضبط یا اجرای ابزار " + type(error).__name__)

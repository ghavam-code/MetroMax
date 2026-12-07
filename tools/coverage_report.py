"""Which metro stations the app knows by 4G, 3G and 2G, per operator (owner, Dec 2026: 3G/2G for phone calls).

    python tools/coverage_report.py            -> work/coverage_3g2g.md

Read-only on data/metro_master.db: verified cells (what the app ships) per station, radio type and operator, station
by station along each line of Tehran and Karaj (other cities have no cells yet).
"""
import sqlite3
from collections import defaultdict
from pathlib import Path

REPO = Path(__file__).resolve().parents[1]
DB = REPO / "data" / "metro_master.db"
OUT = REPO / "work" / "coverage_3g2g.md"
OPERATORS = {"11": "همراه اول", "35": "ایرانسل", "20": "رایتل"}
RATS = [("LTE", "4G"), ("WCDMA", "3G"), ("GSM", "2G")]
NETWORKS = ("متروی تهران", "متروی کرج")


def main() -> None:
    conn = sqlite3.connect(f"file:{DB}?mode=ro", uri=True)
    have: dict[int, set] = defaultdict(set)  # station -> {(mnc, rat)}
    for station, mnc, rat in conn.execute("SELECT station_id, mnc, rat FROM cell_station WHERE status = 'verified'"):
        have[station].add((mnc, rat))
    names = dict(conn.execute("SELECT id, name_fa FROM station"))
    lines = conn.execute("SELECT id, name_fa FROM line WHERE network IN (?, ?) ORDER BY id", NETWORKS).fetchall()
    ops = ["11", "35"]
    cols = [(m, r, label) for r, label in RATS for m in ops]

    out = ["# پوشش 4G / 3G / 2G ایستگاه‌های مترو", "",
           "فقط آنتن‌های تأییدشده (همان‌هایی که برنامه دارد). ✅ دارد، — ندارد. ساخته‌شده با `python tools/coverage_report.py`.", ""]
    seen: set[int] = set()
    totals = defaultdict(int)
    for line_id, line_name in lines:
        # The line's longest direction, in order.
        route = conn.execute("""SELECT r.id FROM route r JOIN route_stop s ON s.route_id = r.id WHERE r.line_id = ?
                                GROUP BY r.id ORDER BY COUNT(*) DESC LIMIT 1""", (line_id,)).fetchone()
        if not route:
            continue
        stations = [r[0] for r in conn.execute("SELECT station_id FROM route_stop WHERE route_id = ? ORDER BY seq", (route[0],))]
        out += [f"## {line_name}", "",
                "| ایستگاه | " + " | ".join(f"{label} {OPERATORS[m]}" for m, r, label in cols) + " |",
                "|---|" + "---|" * len(cols)]
        for s in stations:
            marks = ["✅" if (m, r) in have[s] else "—" for m, r, label in cols]
            out.append(f"| {names.get(s, s)} | " + " | ".join(marks) + " |")
            if s not in seen:
                seen.add(s)
                for m, r, label in cols:
                    totals[(m, r)] += (m, r) in have[s]
        out.append("")
    summary = ["## خلاصه", "", f"ایستگاه‌ها (بی‌تکرار): {len(seen)}", ""]
    for m, r, label in cols:
        summary.append(f"- {label} {OPERATORS[m]}: {totals[(m, r)]} ایستگاه دارد، {len(seen) - totals[(m, r)]} ندارد")
    with_3g = sorted({names.get(s, str(s)) for s in seen if any((m, "WCDMA") in have[s] for m in ops)})
    with_2g = sorted({names.get(s, str(s)) for s in seen if any((m, "GSM") in have[s] for m in ops)})
    summary += ["", "**دارای 3G:** " + ("، ".join(with_3g) or "هیچ"), "", "**دارای 2G:** " + ("، ".join(with_2g) or "هیچ"), ""]
    OUT.write_text("\n".join(out[:4] + summary + out[4:]), encoding="utf-8")
    print(f"{OUT}  stations={len(seen)}")
    for m, r, label in cols:
        print(f"{label} {m}: {totals[(m, r)]}/{len(seen)}")


if __name__ == "__main__":
    main()

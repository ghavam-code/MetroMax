"""Inventory of packaged voice clips. Does not generate or rewrite audio."""
from __future__ import annotations

import hashlib
import sqlite3
from collections import defaultdict
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
VOICE = ROOT / "android" / "app" / "src" / "main" / "assets" / "voice"
DB = ROOT / "android" / "app" / "src" / "main" / "assets" / "database" / "metro.db"
OUT = Path(__file__).resolve().parent / "VOICE_AUDIT.md"


def main() -> None:
    files = sorted(VOICE.glob("*.mp3"))
    hashes = defaultdict(list)
    total = 0
    tiny = []
    for p in files:
        data = p.read_bytes()
        total += len(data)
        hashes[hashlib.sha256(data).hexdigest()].append(p.name)
        if len(data) < 500 or data[:3] not in (b"ID3", b"\xff\xfb", b"\xff\xf3", b"\xff\xf2"):
            # Accept common MPEG headers as well as ID3.
            if len(data) < 500:
                tiny.append(p.name)
    con = sqlite3.connect(f"file:{DB.as_posix()}?mode=ro", uri=True)
    ids = [
        int(r[0])
        for r in con.execute(
            "SELECT DISTINCT s.id FROM station s JOIN route_stop rs ON rs.station_id = s.id"
        )
    ]
    names = {int(i): n for i, n in con.execute("SELECT id, name_fa FROM station")}
    con.close()
    have = {int(p.stem[1:]) for p in files if p.stem.startswith("s") and p.stem[1:].isdigit()}
    brt = [i for i in ids if i >= 5001]
    metro = [i for i in ids if i < 5001]
    missing_brt = [i for i in brt if i not in have]
    missing_tehran_metro = [i for i in metro if i < 1000 and i not in have]
    dup = {h: names_ for h, names_ in hashes.items() if len(names_) > 1}
    lines = [
        "# ممیزی فایل‌های صوتی",
        "",
        f"- تعداد فایل: {len(files)}",
        f"- حجم خام: {total} بایت",
        f"- ایستگاه BRT فعال با صوت: {len(brt) - len(missing_brt)}/{len(brt)}",
        f"- مترو تهران بدون صوت: {missing_tehran_metro or 'هیچ'}",
        f"- BRT بدون صوت: {missing_brt or 'هیچ'}",
        f"- فایل خیلی کوچک: {tiny or 'هیچ'}",
        f"- گروه‌های با محتوای یکسان: {len(dup)}",
        "",
        "## نمونه‌های مسیر مالک",
        "",
    ]
    for sid in (5064, 5063, 5062, 142, 101, 5244):
        p = VOICE / f"s{sid}.mp3"
        lines.append(
            f"- {sid} {names.get(sid, '?')}: {'موجود ' + str(p.stat().st_size) + ' بایت' if p.exists() else 'مفقود'}"
        )
    for phrase in ("p_walk", "p_towards", "p_dest", "p_next", "p_transfer"):
        p = VOICE / f"{phrase}.mp3"
        lines.append(f"- {phrase}: {'موجود ' + str(p.stat().st_size) + ' بایت' if p.exists() else 'مفقود'}")
    lines += ["", "## محتوای تکراری", ""]
    for group in sorted(dup.values(), key=lambda g: g[0]):
        labeled = []
        for name in group:
            if name.startswith("s") and name[1:-4].isdigit():
                sid = int(name[1:-4])
                labeled.append(f"{name} ({names.get(sid, '?')})")
            else:
                labeled.append(name)
        lines.append("- " + " = ".join(labeled))
    OUT.write_text("\n".join(lines) + "\n", encoding="utf-8")
    print(f"wrote {OUT} files={len(files)} bytes={total} dup_groups={len(dup)}")


if __name__ == "__main__":
    main()

"""Makes the offline station-name voices (assets/voice/s<id>.mp3 and the phrase clips).

Run once from the project root:  python tools/gen_voices.py
Needs `pip install edge-tts` and internet; the app itself never goes online for them.
"""
import asyncio
import re
import sqlite3
from pathlib import Path

import edge_tts

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "android/app/src/main/assets/voice"
VOICE = "fa-IR-DilaraNeural"

PHRASES = {
    "p_dest": "مقصد شما",
    "p_transfer": "تعویض خط در",
    "p_next": "ایستگاه بعدی",
}


def spoken(name: str) -> str:
    return re.sub(r"\s*\((ره|خط ۱)\)", "", name).strip()


def overrides() -> dict:
    """Hand-written pronunciations (with vowel marks): tools/voice_pronunciations.csv, station_id,spoken."""
    path = ROOT / "tools/voice_pronunciations.csv"
    out = {}
    for line in path.read_text(encoding="utf-8").splitlines()[1:]:
        if "," in line:
            i, t = line.split(",", 1)
            out[int(i)] = t.strip()
    return out


async def make(text: str, path: Path, force: bool = False) -> None:
    if path.exists() and path.stat().st_size > 500 and not force:
        return
    for attempt in range(4):
        try:
            await edge_tts.Communicate(text, VOICE, rate="-8%").save(str(path))
            return
        except Exception as e:  # network hiccup: try again
            print("retry", path.name, e)
            await asyncio.sleep(2 * (attempt + 1))
    print("FAILED", path.name)


async def main() -> None:
    OUT.mkdir(parents=True, exist_ok=True)
    db = sqlite3.connect(ROOT / "data/metro_master.db")
    rows = db.execute(
        "SELECT DISTINCT s.id, s.name_fa FROM station s JOIN route_stop rs ON rs.station_id = s.id "
        "JOIN route r ON r.id = rs.route_id WHERE r.line_id LIKE 'tehran%' ORDER BY s.id"
    ).fetchall()
    fix = overrides()
    jobs = [(fix.get(i, spoken(n)), OUT / f"s{i}.mp3", i in fix) for i, n in rows] + [(t, OUT / f"{k}.mp3", False) for k, t in PHRASES.items()]
    sem = asyncio.Semaphore(4)

    async def run(t, p, force):
        async with sem:
            await make(t, p, force)

    await asyncio.gather(*(run(t, p, f) for t, p, f in jobs))
    total = sum(p.stat().st_size for p in OUT.glob("*.mp3"))
    print(f"{len(list(OUT.glob('*.mp3')))} files, {total / 1024:.0f} KB")


asyncio.run(main())

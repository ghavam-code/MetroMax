# -*- coding: utf-8 -*-
"""Fifty Live/Trip switches through the real menu on a disposable emulator."""
import os
import re
import time

import emu_qa as q

PKG = "ir.metromax.debug"
OUT = os.path.join(q.ROOT, "benchmarks", "raw", "memory-cycles-emulator.txt")


def grab(text, name):
    match = re.search(rf"{re.escape(name)}:\s+(\d+)", text)
    return int(match.group(1)) if match else -1


def sample(tag):
    mem = q.sh("dumpsys", "meminfo", PKG)
    acts = q.sh("dumpsys", "activity", "activities")
    live = len(re.findall(r"ir\.metromax", acts))
    gfx = q.sh("dumpsys", "gfxinfo", PKG)
    gc = "gc=" + str(len(re.findall(r"GC", gfx)))
    line = (
        f"{tag} pss={grab(mem,'TOTAL PSS')} rss={grab(mem,'TOTAL RSS')} "
        f"java={grab(mem,'Java Heap')} native={grab(mem,'Native Heap')} "
        f"graphics={grab(mem,'Graphics')} mentions={live} {gc}"
    )
    print(line, flush=True)
    return line, mem


def go(section):
    xml = q.dump()
    if not q.find(section, xml, exact=True):
        q.tap_text("منو", exact=True)
    q.tap_text(section, exact=True)
    time.sleep(0.4)


def main():
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    q.adb("shell", "am", "start", "-n", "ir.metromax.debug/ir.metromax.ui.MainActivity")
    time.sleep(2.0)
    q.require_app()
    lines = []
    first, _ = sample("start")
    lines.append(first)
    xml = q.dump()
    labels = [n[0] for n in q.nodes(xml)]
    if "نقشه زنده" not in labels and "سفر" not in labels:
        # Already inside a section: still use the menu for every switch.
        pass
    for i in range(1, 51):
        go("سفر")
        trip = [n[0] for n in q.nodes(q.dump())]
        if "سفر" not in trip and "ایستگاه مقصد" not in "".join(trip) and "شروع سفر" not in trip:
            raise SystemExit("NOT_TRIP " + str(trip[:12]))
        go("نقشه زنده")
        live = [n[0] for n in q.nodes(q.dump())]
        if "لایه‌های نقشه" not in live and "جستجوی ایستگاه…" not in live:
            raise SystemExit("NOT_LIVE " + str(live[:12]))
        if i in (1, 10, 25, 50):
            line, _ = sample(f"cycle{i}")
            lines.append(line)
    last, mem = sample("end")
    lines.append(last)
    open(OUT, "w", encoding="utf-8").write("\n".join(lines) + "\n\n" + mem)
    print("WROTE", OUT)


if __name__ == "__main__":
    main()

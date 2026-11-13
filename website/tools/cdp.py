"""Real-time screenshots of the offline site through Chrome's DevTools protocol (animations really run).

    python website/tools/cdp.py desktop 0 1500 3000        # window 1280x900, scroll positions in px
    python website/tools/cdp.py mobile 0 900               # window 390x844 (touch/mobile emulation)
    python website/tools/cdp.py eval desktop 3000 "js"     # prints the value of a JS expression after scrolling
Output: %TEMP%/metromax_shots/c_<kind>_<y>.png
"""
import asyncio
import base64
import json
import subprocess
import sys
import tempfile
import time
import urllib.request
from pathlib import Path

import websockets

SITE = Path(__file__).resolve().parent.parent / "site"
CHROME = r"C:\Program Files\Google\Chrome\Application\chrome.exe"
OUT = Path(tempfile.gettempdir()) / "metromax_shots"
OUT.mkdir(exist_ok=True)
SIZES = {"desktop": (1280, 900, 1, False), "mobile": (390, 844, 2, True)}
PORT = 9333


async def session(kind, steps):
    w, h, scale, mobile = SIZES[kind]
    proc = subprocess.Popen([CHROME, "--headless=new", "--disable-gpu", f"--remote-debugging-port={PORT}", "--hide-scrollbars",
                             f"--user-data-dir={tempfile.mkdtemp()}", "about:blank"], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    try:
        for _ in range(50):
            try:
                tabs = json.load(urllib.request.urlopen(f"http://127.0.0.1:{PORT}/json"))
                break
            except Exception:
                time.sleep(0.2)
        ws_url = next(t["webSocketDebuggerUrl"] for t in tabs if t["type"] == "page")
        async with websockets.connect(ws_url, max_size=64 * 1024 * 1024) as ws:
            n = 0

            async def call(method, **params):
                nonlocal n
                n += 1
                await ws.send(json.dumps({"id": n, "method": method, "params": params}))
                while True:
                    msg = json.loads(await ws.recv())
                    if msg.get("id") == n:
                        return msg.get("result", {})

            await call("Emulation.setDeviceMetricsOverride", width=w, height=h, deviceScaleFactor=scale, mobile=mobile)
            await call("Page.enable")
            await call("Page.navigate", url=(SITE / "index.html").as_uri())
            await asyncio.sleep(2.5)
            await steps(call)
    finally:
        proc.terminate()


async def shots(kind, ys):
    async def steps(call):
        for y in ys:
            await call("Runtime.evaluate", expression=f"window.scrollTo({{top:{y},behavior:'instant'}})")
            await asyncio.sleep(4.5)
            r = await call("Page.captureScreenshot", format="png")
            path = OUT / f"c_{kind}_{y}.png"
            path.write_bytes(base64.b64decode(r["data"]))
            print(path)
    await session(kind, steps)


async def evaluate(kind, y, expr):
    async def steps(call):
        await call("Runtime.evaluate", expression=f"window.scrollTo({{top:{y},behavior:'instant'}})")
        await asyncio.sleep(4.5)
        r = await call("Runtime.evaluate", expression=expr, returnByValue=True)
        print(json.dumps(r.get("result", {}).get("value"), ensure_ascii=False))
    await session(kind, steps)


if __name__ == "__main__":
    if sys.argv[1] == "eval":
        asyncio.run(evaluate(sys.argv[2], int(sys.argv[3]), sys.argv[4]))
    else:
        asyncio.run(shots(sys.argv[1], [int(a) for a in sys.argv[2:]]))

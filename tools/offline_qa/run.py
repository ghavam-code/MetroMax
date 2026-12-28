"""Run a private Release probe on a fresh emulator. No tokens, cleartext server settings or public writes."""
import argparse
import base64
import json
from pathlib import Path
import re
import socketserver
import struct
import subprocess
import sys
import threading

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "publish"))
from offline_files import android_key, verified_set

PORT = 18762
APP = "ir.metromax.offlineqa"
CHUNK = 1024 * 1024


def run(adb, serial, folder):
    if not re.fullmatch(r"emulator-\d+", serial):
        raise ValueError("Disposable emulator required")

    def command(*args):
        return subprocess.check_output([adb, "-s", serial, *args], timeout=180).decode(errors="replace")

    if command("shell", "getprop", "ro.kernel.qemu").strip() != "1":
        raise RuntimeError("Not an emulator")
    rows = verified_set(folder, android_key())
    files = {name: data for _, name, data in rows}
    index = json.loads((folder / "index.json").read_text())["network_rows_v1"]
    _, dataset, version, digest, minimum = index["header"].split("|")
    network = dict(dataset=dataset, version=int(version), min_app_version=int(minimum),
                   checksum_sha256=digest, signature=index["signature"],
                   data=(folder / "network_rows_v1.gz").read_bytes().hex())

    class Fixture(socketserver.StreamRequestHandler):
        def handle(self):
            self.connection.settimeout(10)
            name, number = self.rfile.readline(256).decode().split()
            offset = int(number)
            if name == "network":
                answer = network
            else:
                blob = files[name]
                if not 0 <= offset < len(blob) or offset % CHUNK:
                    return
                answer = dict(size=len(blob), data=base64.b64encode(blob[offset:offset + CHUNK]).decode())
            payload = json.dumps(answer).encode()
            self.wfile.write(struct.pack(">I", len(payload)) + payload)

    def exercise(phase):
        result = command("shell", "am", "instrument", "-w", "-e", "phase", phase,
                         APP + "/ir.metromax.online.OfflineProbe")
        if "probe=PASS-" + phase not in result:
            raise RuntimeError(next((s for s in result.splitlines() if "probe=" in s), "probe failed"))
        print("passed", phase, flush=True)

    route = f"tcp:{PORT}"
    with socketserver.TCPServer(("127.0.0.1", PORT), Fixture) as server:
        command("reverse", route, route)
        threading.Thread(target=server.serve_forever, daemon=True).start()
        try:
            exercise("first")
        finally:
            server.shutdown()
            command("reverse", "--remove", route)
    command("shell", "am", "force-stop", APP)
    exercise("cold")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--adb", default="adb")
    parser.add_argument("--serial", required=True)
    parser.add_argument("folder", type=Path)
    args = parser.parse_args()
    run(args.adb, args.serial, args.folder)

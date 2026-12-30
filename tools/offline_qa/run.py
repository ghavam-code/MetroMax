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


def check_apk(apk, folder):
    """Fail closed if Gradle compiled the regular public key into the isolated probe."""
    from zipfile import ZipFile
    key = (folder / "public.hex").read_bytes()
    with ZipFile(apk) as archive:
        dex = [archive.read(name) for name in archive.namelist() if name.endswith(".dex")]
    if not any(key in entry for entry in dex) or any(android_key().encode() in entry for entry in dex):
        raise ValueError("Unexpected verifier in probe")


def run(adb, serial, folder, restart=False, recover=False, edges=False):
    if not re.fullmatch(r"emulator-\d+", serial):
        raise ValueError("Disposable emulator required")

    def command(*args):
        return subprocess.check_output([adb, "-s", serial, *args], timeout=180).decode(errors="replace")

    if command("shell", "getprop", "ro.kernel.qemu").strip() != "1":
        raise RuntimeError("Not an emulator")
    paired = (folder / "public.hex").is_file()
    key = (folder / "public.hex").read_text(encoding="ascii").strip() if paired else android_key()

    def load(folder):
        rows = verified_set(folder, key)
        files = {name: data for _, name, data in rows}
        index = json.loads((folder / "index.json").read_text())["network_rows_v1"]
        _, dataset, version, digest, minimum = index["header"].split("|")
        network = dict(dataset=dataset, version=int(version), min_app_version=int(minimum),
                       checksum_sha256=digest, signature=index["signature"],
                       data=(folder / "network_rows_v1.gz").read_bytes().hex())
        return files, network

    if recover or edges:
        if (recover and edges) or restart or not paired or not command("emu", "avd", "name").startswith("MetroMax_OfflineQA_"):
            raise ValueError("Recovery requires previously tested disposable offline QA AVD")
        if "Active default network: none" not in command("shell", "dumpsys", "connectivity"):
            raise ValueError("Disconnect the test emulator before recovery")
    files, network = load(folder / ("1002" if recover else "1001") if paired else folder)

    if restart and (not paired or not command("emu", "avd", "name").startswith("MetroMax_OfflineQA_")):
        raise ValueError("Reboot requires the dedicated disposable MetroMax_OfflineQA_ AVD and paired fixtures")
    if restart:
        # The disposable AVD can re-enable cellular connectivity across reboot even without a phone service.
        command("shell", "cmd", "connectivity", "airplane-mode", "enable")
        command("shell", "svc", "wifi", "disable")
    interrupt = threading.Event()
    interrupted = threading.Event()

    class Fixture(socketserver.StreamRequestHandler):
        def handle(self):
            self.connection.settimeout(10)
            name, number = self.rfile.readline(256).decode().split()
            offset = int(number)
            if name == "network":
                answer = network
            else:
                if interrupt.is_set() and offset > 0:
                    interrupt.clear()
                    interrupted.set()
                    command("shell", "am", "force-stop", APP)
                    return
                blob = files[name]
                if not 0 <= offset < len(blob) or offset % CHUNK:
                    return
                answer = dict(size=len(blob), data=base64.b64encode(blob[offset:offset + CHUNK]).decode())
            payload = json.dumps(answer).encode()
            self.wfile.write(struct.pack(">I", len(payload)) + payload)

    def exercise(phase):
        command("shell", "am", "force-stop", APP)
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
            if recover:
                exercise("broken")
                exercise("first")
                command("reverse", "--remove", route)
                exercise("coldB")
                return
            exercise("first")
            if edges:
                files, network = load(folder / "1002")
                result = command("shell", "am", "instrument", "-w", "-e", "phase", "precommit",
                                 APP + "/ir.metromax.online.OfflineProbe")
                if "Process crashed" not in result and "Process died" not in result:
                    raise RuntimeError("Publication interruption not confirmed")
                exercise("coldA")
                exercise("resume")
                exercise("coldB")
                exercise("interior")
                exercise("rollback")
                exercise("resume")
                exercise("coldB")
                exercise("lostKey")
                exercise("broken")
                exercise("reinstall")
                command("reverse", "--remove", route)
                exercise("coldB")
                return
            if paired:
                command("reverse", "--remove", route)
                if restart:
                    import time
                    boot = command("shell", "cat", "/proc/sys/kernel/random/boot_id")
                    command("reboot")
                    time.sleep(6)
                    command("wait-for-device")
                    for _ in range(90):
                        if command("shell", "getprop", "sys.boot_completed").strip() == "1":
                            break
                        time.sleep(3)
                    else:
                        raise TimeoutError("Emulator boot")
                    if boot == command("shell", "cat", "/proc/sys/kernel/random/boot_id"):
                        raise RuntimeError("Reboot not verified")
                    if "Active default network: none" not in command("shell", "dumpsys", "connectivity"):
                        raise RuntimeError("Test requires an offline emulator")
                    print("verified offline reboot", flush=True)
                exercise("coldA")
                command("reverse", route, route)
                files, network = load(folder / "1002")
                if restart:
                    interrupt.set()
                    try:
                        exercise("update")
                    except (RuntimeError, subprocess.CalledProcessError):
                        if not interrupted.is_set():
                            raise
                    else:
                        raise RuntimeError("Expected process interruption")
                    command("reverse", "--remove", route)
                    exercise("coldA")
                    command("reverse", route, route)
                exercise("update")
                command("reverse", "--remove", route)
                exercise("coldB")
                if restart:
                    exercise("lostKey")
                    exercise("broken")
                    return
                command("reverse", route, route)
                files, network = load(folder / "1001")
                exercise("downgrade")
                exercise("schema")
                exercise("rollback")
                files, network = load(folder / "1002")
                exercise("update")
        finally:
            server.shutdown()
            if route in command("reverse", "--list"):
                command("reverse", "--remove", route)
    if paired:
        exercise("coldB")
        exercise("damage")
        exercise("rollback")
        exercise("truncate")
        exercise("broken")
    else:
        exercise("cold")


def live_check(adb, serial, folder, phase):
    """Check only the isolated guest package on an approved emulator. Never return private contents."""
    if not re.fullmatch(r"emulator-\d+", serial):
        raise ValueError("Emulator required")

    def command(*args):
        return subprocess.check_output([adb, "-s", serial, *args], timeout=480).decode(errors="replace")

    if (command("shell", "getprop", "ro.kernel.qemu").strip() != "1" or
            command("emu", "avd", "name").splitlines()[0] != "MetroAudit167"):
        raise ValueError("Wrong test environment")
    network = command("shell", "dumpsys", "connectivity")
    if phase == "cold" and "Active default network: none" not in network:
        raise ValueError("Disconnect the emulator first")
    generation = verified_set(folder, android_key())[0][0]
    output = command("shell", "am", "instrument", "-w", "-e", "generation", str(generation),
                     "-e", "phase", phase, APP + "/ir.metromax.online.OfflineProbe")
    for line in output.splitlines():
        if re.fullmatch(r"INSTRUMENTATION_RESULT: (issue|activationMs|openMs|probe)=[A-Za-z0-9._:-]+", line):
            print(line)
    if f"probe=PASS-{phase}" not in output:
        raise RuntimeError("Independent probe failed")
    if command("shell", "id", "-u").strip() == "0":
        # Only sizes and fixed labels leave the disposable emulator.
        stats = command("shell", f"""cd /data/user/0/{APP} || exit 1
        du -sk . | cut -f1
        for f in databases/reference-v2-*.db no_backup/offline-set/{generation}/*.db; do
            test -f "$f" || exit 2
            stat -c %s "$f"
            if head -c 16 "$f" | grep -q 'SQLite format'; then exit 3; fi
        done
        find no_backup/offline-set files/reference_update databases -type f 2>/dev/null |
            grep -Ec '(metro.db|[.]part|[.]csv|[.]json|[.]new|[.]tmp)$' || true""").splitlines()
        if len(stats) != 4 or stats[-1] != "0":
            raise ValueError("Review private storage layout")
        print("private_KiB network_bytes structured_bytes residuals", *map(int, stats))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--adb", default="adb")
    parser.add_argument("--serial", required=True)
    parser.add_argument("folder", type=Path)
    parser.add_argument("--restart", action="store_true", help="Reboot dedicated disposable AVD and kill partial B")
    parser.add_argument("--recover", action="store_true", help="Redeliver signed B after lostKey and verify offline")
    parser.add_argument("--edges", action="store_true", help="Fresh disposable probe only: interrupt commit and recover key loss")
    parser.add_argument("--live", choices=("online", "cold"), help="Dedicated test APK and authorized guest only")
    args = parser.parse_args()
    if args.live:
        if args.restart or args.recover or args.edges:
            parser.error("Live probe cannot run destructive fixture scenarios")
        live_check(args.adb, args.serial, args.folder, args.live)
        sys.exit(0)
    run(args.adb, args.serial, args.folder, args.restart, args.recover, args.edges)

"""Temporary loopback-only Android CONNECT relay. No TLS termination or account access."""
import argparse
import select
import socket
import socketserver
import subprocess
import time

HOST = "dhdfumrmiymbyfdnlois.supabase.co"
KEYS = ("http_proxy", "global_http_proxy_host", "global_http_proxy_port",
        "global_http_proxy_exclusion_list", "global_proxy_pac_url")


class Tunnel(socketserver.BaseRequestHandler):
    """Only tunnel the direct MetroMax API. Android verifies the original TLS certificate."""
    def handle(self):
        client = self.request
        client.settimeout(12)
        try:
            data = bytearray()
            while not data.endswith(b"\r\n\r\n"):
                chunk = client.recv(1)
                if not chunk or len(data) >= 8192:
                    return
                data.extend(chunk)
            if data.split(b"\r\n", 1)[0].split()[:2] != [b"CONNECT", (HOST + ":443").encode()]:
                client.sendall(b"HTTP/1.1 502 Bad Gateway\r\nConnection: close\r\n\r\n")
                return
            with socket.create_connection((HOST, 443), timeout=12) as remote:
                client.sendall(b"HTTP/1.1 200 Connection Established\r\n\r\n")
                print("API connected", flush=True)
                while True:
                    ready = select.select([client, remote], [], [], 65)[0]
                    if not ready:
                        return
                    for source in ready:
                        block = source.recv(65536)
                        if not block:
                            return
                        (remote if source is client else client).sendall(block)
        except OSError:
            return


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True)
    parser.add_argument("--seconds", type=int, default=120)
    args = parser.parse_args()
    if not 30 <= args.seconds <= 300:
        parser.error("Use 30 to 300 seconds")

    def adb(*command):
        result = subprocess.run(["adb", "-s", args.serial, *command], capture_output=True, timeout=15)
        if result.returncode:
            raise RuntimeError("ADB failed. Check USB connection.")
        return result.stdout.decode().strip()

    def settings(*command):
        return adb("shell", "settings", *command)

    def original():
        return all(settings("get", "global", key) == "null" for key in KEYS)

    if not original():
        parser.error("Existing proxy configuration, refusing to change it")
    with socketserver.ThreadingTCPServer(("127.0.0.1", 0), Tunnel) as server:
        server.daemon_threads = True
        server.timeout = 0.5
        port = server.server_address[1]
        route = f"tcp:{port}"
        proxy = f"127.0.0.1:{port}"
        adb("reverse", "--no-rebind", route, route)
        try:
            settings("put", "global", "http_proxy", proxy)
            if settings("get", "global", "http_proxy") != proxy:
                raise RuntimeError("Android did not apply the USB proxy")
            print("Temporary relay ready", flush=True)
            for package in ("ir.metromax", "ir.metromax.admin"):
                adb("shell", "am", "start", "-n", package + "/ir.metromax.ui.MainActivity")
                print(package, flush=True)
                end = time.monotonic() + args.seconds / 2
                while time.monotonic() < end:
                    server.handle_request()
        finally:
            try:
                if settings("get", "global", "http_proxy") == proxy:
                    settings("put", "global", "http_proxy", ":0")
                    time.sleep(2)
                    for key in KEYS:
                        settings("delete", "global", key)
                if not original():
                    raise RuntimeError("Check Android proxy state")
            finally:
                adb("reverse", "--remove", route)
            print("Proxy restored and relay removed")


if __name__ == "__main__":
    main()

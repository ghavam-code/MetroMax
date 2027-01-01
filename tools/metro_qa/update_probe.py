"""Build two detached, disposable User Release variants for an offline loopback update test."""
import argparse
import hashlib
import http.server
import json
import os
from pathlib import Path
import secrets
import shutil
import ssl
import subprocess
import time

HERE = Path(__file__).resolve().parent
ANDROID = HERE.parents[1] / "android"
PACKAGE = "ir.metromax.updateqa"


def replace(path, old, new):
    text = path.read_text(encoding="utf8")
    if text.count(old) != 1:
        raise ValueError(f"review fixture adapter in {path.name}")
    path.write_text(text.replace(old, new), encoding="utf8")


def build(folder):
    folder.mkdir(parents=True, exist_ok=False)
    stage = folder / "app182qa"
    app = ANDROID / "app"
    env = dict(os.environ, MM_UPDATE_MODULE=str(stage), MM_PROBE_STORE=str(folder / "probe.jks"),
               MM_PROBE_PASSWORD=secrets.token_hex(24))
    key = Path(env["JAVA_HOME"]) / "bin/keytool.exe"

    def cert(*args):
        return subprocess.check_output([key, *args, "-alias", "probe182", "-keystore", env["MM_PROBE_STORE"],
                                        "-storepass:env", "MM_PROBE_PASSWORD"], env=env)

    cert("-genkeypair", "-keyalg", "RSA", "-validity", "7", "-dname", "CN=Metro local QA")
    pin = hashlib.sha256(cert("-exportcert")).hexdigest()
    from cryptography import x509
    from cryptography.hazmat.primitives import hashes, serialization
    from cryptography.hazmat.primitives.asymmetric import rsa
    import ipaddress
    import datetime as dt
    now = dt.datetime.now(dt.timezone.utc)
    private = rsa.generate_private_key(public_exponent=65537, key_size=2048)
    name = x509.Name([x509.NameAttribute(x509.NameOID.COMMON_NAME, "localhost")])
    tls = (x509.CertificateBuilder().subject_name(name).issuer_name(name).public_key(private.public_key())
           .serial_number(x509.random_serial_number()).not_valid_before(now - dt.timedelta(days=1))
           .not_valid_after(now + dt.timedelta(days=7))
           .add_extension(x509.SubjectAlternativeName([x509.IPAddress(ipaddress.ip_address("127.0.0.1"))]), False)
           .add_extension(x509.BasicConstraints(ca=True, path_length=None), True).sign(private, hashes.SHA256()))
    (folder / "local.pem").write_bytes(tls.public_bytes(serialization.Encoding.PEM) + private.private_bytes(
        serialization.Encoding.PEM, serialization.PrivateFormat.PKCS8, serialization.NoEncryption()))
    for rel in ["src/main/java", "src/main/res", "src/release", "src/user", "src/userRelease", "src/noFirebase", "schemas"]:
        shutil.copytree(app / rel, stage / rel)
    for rel in ["build.gradle.kts", "proguard-rules.pro", "src/main/AndroidManifest.xml", "src/main/baseline-prof.txt"]:
        shutil.copyfile(app / rel, stage / rel)
    # No production credentials, assets, SDK callbacks or remote accounts.
    res = stage / "src/main/res"
    (res / "raw").mkdir(exist_ok=True)
    (res / "raw/probe_ca.pem").write_bytes(tls.public_bytes(serialization.Encoding.PEM))
    (res / "xml/network_security_config.xml").write_text(
        '<network-security-config><base-config cleartextTrafficPermitted="false"><trust-anchors>'
        '<certificates src="@raw/probe_ca"/></trust-anchors></base-config></network-security-config>')
    (stage / "src/probe.xml").write_text(
        '<manifest xmlns:android="http://schemas.android.com/apk/res/android"><application>'
        '<activity android:name="ir.metromax.update.UpdateProbe" android:exported="true"/>'
        '</application></manifest>')
    code = stage / "src/main/java/ir/metromax"
    shutil.copyfile(HERE / "UpdateProbe.kt", code / "update/UpdateProbe.kt")
    for filename in ["AppUpdate.kt", "UpdatePolicy.kt"]:
        replace(code / "update" / filename, '"ir.metromax"', f'"{PACKAGE}"')
    replace(code / "update/AppUpdate.kt", "URL(address).openConnection()",
            'URL(address.replace("https://metromaxiran.ir/", "https://127.0.0.1:8412/")).openConnection()')
    replace(code / "online/OnlineDatabase.kt", "return (URL(base.trimEnd", 'require(base.startsWith("https://127.0.0.1:"))\n        return (URL(base.trimEnd')
    replace(code / "MetroApp.kt", "        container = AppContainer(this)", '''        getSharedPreferences("base_settings", MODE_PRIVATE).edit()
            .putString("rows", """[{"name":"last_Version_avaible_for_updateing","text_value":"1.1.179"}]""")
            .putLong("fetched_at", System.currentTimeMillis()).commit()
        container = AppContainer(this)''')
    for version in [182, 183]:
        if version == 183:
            replace(stage / "build.gradle.kts", "versionCode = 182", "versionCode = 183")
            replace(stage / "build.gradle.kts", 'versionName = "1.1.178"', 'versionName = "1.1.179"')
        subprocess.run([str(ANDROID / "gradlew.bat"), "--offline", "--max-workers=1",
                        "--project-cache-dir", str(folder / "gradle-cache"), "--no-build-cache",
                        "-Pkotlin.incremental=false", "-PmetroFirebase=off",
                        "-PmetromaxReleaseSignerSha256=" + pin, "-I", str(HERE / "update_probe.gradle"),
                        "-x", "lintVitalUserRelease", "-x", "lintVitalAnalyzeUserRelease",
                        ":app:assembleUserRelease"], cwd=ANDROID, env=env, check=True)
        shutil.copyfile(stage / "build/outputs/apk/user/release/app-user-release.apk", folder / f"{version}.apk")


def serve(folder):
    apk = (folder / "183.apk").read_bytes()
    sha = hashlib.sha256(apk).hexdigest()
    path = "/download/MetroMax-1.1.179-" + sha[:16] + ".apk"
    manifest = json.dumps(dict(package_name=PACKAGE, version_name="1.1.179", version_code=183,
                               sha256=sha, size_bytes=len(apk), url="https://metromaxiran.ir" + path)).encode()

    class Handler(http.server.BaseHTTPRequestHandler):
        accepted = set()

        def do_POST(self):
            if self.headers.get("Transfer-Encoding", "").lower() != "chunked":
                return self.send_error(400)
            data = bytearray()
            while True:
                count = int(self.rfile.readline(64).strip(), 16)
                if count > 1024 or len(data) > 1024:
                    return self.send_error(413)
                data.extend(self.rfile.read(count))
                self.rfile.read(2)
                if not count:
                    break
            if data != b'{"synthetic":1}':
                return self.send_error(400)
            case = self.path.rsplit("/", 1)[-1]
            if case == "lost":
                self.accepted.add(bytes(data))
                self.close_connection = True
                return
            if case == "again":
                assert bytes(data) in self.accepted
                self.accepted.add(bytes(data))
                assert len(self.accepted) == 1
            status = int(case) if case.isdigit() else 403 if case == "expired" else 200
            self.send_response(status)
            if status == 429:
                self.send_header("Retry-After", "60")
            self.end_headers()
            self.wfile.write(b'true' if case == "again" else b'{"code":"P0001","message":"session_ended"}')

        def do_GET(self):
            if self.path not in (path, "/update.json"):
                return self.send_error(404)
            data = apk if self.path == path else manifest
            offset = int(self.headers.get("Range", "bytes=0-")[6:-1])
            self.send_response(206 if offset else 200)
            if offset:
                self.send_header("Content-Range", f"bytes {offset}-{len(data)-1}/{len(data)}")
            self.send_header("Content-Length", str(len(data) - offset))
            self.end_headers()
            print(len(data), offset, flush=True)
            for i in range(offset, len(data), 65536):
                self.wfile.write(data[i:i+65536])
                time.sleep(.06)

    server = http.server.ThreadingHTTPServer(("127.0.0.1", 8412), Handler)
    context = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    context.load_cert_chain(folder / "local.pem")
    server.socket = context.wrap_socket(server.socket, server_side=True)
    server.serve_forever()


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("action", choices=("build", "serve"))
    parser.add_argument("folder", type=Path)
    args = parser.parse_args()
    folder = args.folder.resolve()
    if folder.is_relative_to(ANDROID.parent):
        parser.error("Use a fresh private directory outside the repository")
    (build if args.action == "build" else serve)(folder)

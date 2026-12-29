"""Connect to MetroMax Firebase without the web console.

The Firebase website often fails on this network. These commands use the Google APIs instead.

    python tools/firebase/connect.py probe
    python tools/firebase/connect.py status
    python tools/firebase/connect.py crashes

`probe` needs no login. `status` and `crashes` need a short-lived Google access token from
Cloud Shell or gcloud. Never print the token, never commit it, and never create a service account.
"""
from __future__ import annotations

import argparse
import json
import os
import socket
import ssl
import subprocess
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path

HERE = Path(__file__).resolve().parent
TOKEN_FILE = HERE / ".access-token"
PROJECT_ID = "metromax-monitor"
PROJECT_NUMBER = "907260959343"
PACKAGES = (
    "ir.metromax",
    "ir.metromax.admin",
    "ir.metromax.debug",
    "ir.metromax.admin.debug",
)
HOSTS = (
    "console.firebase.google.com",
    "console.cloud.google.com",
    "firebase.googleapis.com",
    "firebasecrashlytics.googleapis.com",
    "accounts.google.com",
    "oauth2.googleapis.com",
)
USER_AGENT = "MetroMaxFirebaseConnect/1"


def local_intercept(addresses: list[str]) -> bool:
    """True when DNS answers with a loopback or private intercept instead of Google."""
    return any(addr.startswith("127.") or addr.startswith("10.") or addr.startswith("192.168.") for addr in addresses)


def resolve(host: str) -> list[str]:
    infos = socket.getaddrinfo(host, 443, type=socket.SOCK_STREAM)
    return sorted({item[4][0] for item in infos})


def tls_ok(host: str, address: str, timeout: float = 8) -> tuple[bool, str]:
    try:
        raw = socket.create_connection((address, 443), timeout=timeout)
        with ssl.create_default_context().wrap_socket(raw, server_hostname=host) as wrapped:
            cert = wrapped.getpeercert() or {}
        issuer = dict(item[0] for item in cert.get("issuer", ()))
        return True, issuer.get("organizationName") or issuer.get("commonName") or "ok"
    except OSError as error:
        return False, f"{type(error).__name__}: {error}"


def request(url: str, token: str | None = None, timeout: float = 20) -> tuple[int | None, object]:
    headers = {"User-Agent": USER_AGENT, "Accept": "application/json"}
    if token:
        headers["Authorization"] = f"Bearer {token}"
        headers["x-goog-user-project"] = PROJECT_ID
    req = urllib.request.Request(url, headers=headers)
    try:
        with urllib.request.urlopen(req, timeout=timeout) as response:
            body = response.read()
            if not body:
                return response.status, {}
            try:
                return response.status, json.loads(body.decode())
            except json.JSONDecodeError:
                return response.status, body[:200].decode("utf-8", "replace")
    except urllib.error.HTTPError as error:
        raw = error.read()
        try:
            parsed: object = json.loads(raw.decode())
        except (json.JSONDecodeError, UnicodeDecodeError):
            parsed = raw[:300].decode("utf-8", "replace")
        return error.code, parsed
    except (urllib.error.URLError, TimeoutError, OSError) as error:
        return None, f"{type(error).__name__}: {error}"


def redact(value: object) -> object:
    """Drop token-like strings before anything is printed."""
    if isinstance(value, dict):
        return {key: ("<redacted>" if "token" in key.lower() else redact(item)) for key, item in value.items()}
    if isinstance(value, list):
        return [redact(item) for item in value]
    if isinstance(value, str) and (value.startswith("ya29.") or value.startswith("Bearer ")):
        return "<redacted>"
    return value


def load_token() -> str:
    for name in ("METROMAX_FIREBASE_TOKEN", "GOOGLE_ACCESS_TOKEN"):
        value = os.environ.get(name, "").strip()
        if value:
            return value
    if TOKEN_FILE.is_file():
        value = TOKEN_FILE.read_text(encoding="utf-8").strip()
        if value:
            return value
    gcloud = shutil_which("gcloud")
    if gcloud:
        result = subprocess.run(
            [gcloud, "auth", "print-access-token"],
            capture_output=True, text=True, timeout=30, check=False,
        )
        if result.returncode == 0 and result.stdout.strip():
            return result.stdout.strip()
    raise SystemExit(
        "no Google access token. In Cloud Shell run: gcloud auth login --no-launch-browser\n"
        "then: gcloud auth print-access-token\n"
        "put that one line in tools/firebase/.access-token or set GOOGLE_ACCESS_TOKEN.\n"
        "Do not commit the token and do not paste it into chat."
    )


def shutil_which(name: str) -> str | None:
    from shutil import which
    found = which(name)
    if found:
        return found
    if os.name == "nt":
        return which(name + ".cmd")
    return None


def probe() -> int:
    """Unauthenticated reachability. A 401 or 403 from the API means the network reached Google."""
    failed = 0
    print(f"project {PROJECT_ID} number {PROJECT_NUMBER}")
    for host in HOSTS:
        try:
            addresses = resolve(host)
        except OSError as error:
            print(f"dns {host} FAIL {type(error).__name__}")
            failed += 1
            continue
        intercept = local_intercept(addresses)
        print(f"dns {host} {','.join(addresses)} {'INTERCEPT' if intercept else 'PUBLIC'}")
        ok, detail = tls_ok(host, addresses[0])
        print(f"tls {host} {'OK' if ok else 'FAIL'} {detail}")
        if not ok:
            failed += 1

    checks = (
        ("management", f"https://firebase.googleapis.com/v1beta1/projects/{PROJECT_ID}", {401, 403}),
        ("crashlytics", (
            "https://firebasecrashlytics.googleapis.com/v1alpha/"
            f"projects/{PROJECT_ID}/apps/{PROJECT_NUMBER}:android:probe/reports"
        ), {401, 403}),
        ("console", f"https://console.firebase.google.com/project/{PROJECT_ID}/overview", {200, 302, 303}),
    )
    for name, url, expect in checks:
        status, body = request(url)
        reached = status in expect
        if name == "console" and not reached:
            print(f"http {name} status={status} UNRELIABLE")
            print(f"  {redact(body)}")
            continue
        print(f"http {name} status={status} {'REACHED' if reached else 'FAIL'}")
        if not reached:
            print(f"  {redact(body)}")
            failed += 1
    print("console_ui unreliable")
    print("use status/crashes with a token; do not trust the Firebase homepage project list")
    return 1 if failed else 0


def api(token: str, url: str) -> object:
    status, body = request(url, token=token)
    if status != 200:
        raise SystemExit(f"api {status} {url.split('googleapis.com', 1)[-1]} {redact(body)}")
    return body


def status_cmd(token: str) -> int:
    project = api(token, f"https://firebase.googleapis.com/v1beta1/projects/{PROJECT_ID}")
    print("project", project.get("projectId"), project.get("state"), project.get("displayName"))
    apps = api(token, f"https://firebase.googleapis.com/v1beta1/projects/{PROJECT_ID}/androidApps")
    found = []
    for app in apps.get("apps", []):
        found.append(app.get("packageName"))
        print("app", app.get("packageName"), app.get("appId"), app.get("state"))
    missing = [name for name in PACKAGES if name not in found]
    if missing:
        print("missing", ",".join(missing))
        return 1
    print("apps", len(found))
    return 0


def crash_apps(token: str) -> list[tuple[str, str]]:
    apps = api(token, f"https://firebase.googleapis.com/v1beta1/projects/{PROJECT_ID}/androidApps")
    rows = []
    for app in apps.get("apps", []):
        package = app.get("packageName") or ""
        app_id = app.get("appId") or ""
        if package and app_id:
            rows.append((package, app_id))
    return rows


def crashes_cmd(token: str) -> int:
    """Read Crashlytics issue groups. Empty groups mean the API worked and no report is stored."""
    any_issue = False
    for package, app_id in crash_apps(token):
        parent = f"projects/{PROJECT_ID}/apps/{urllib.parse.quote(app_id, safe=':')}"
        listed = api(token, f"https://firebasecrashlytics.googleapis.com/v1alpha/{parent}/reports")
        names = [item.get("name", "") for item in listed.get("reports", [])]
        report = next((name for name in names if name.endswith("/topIssues") or name.endswith("/issues")), None)
        if report is None and names:
            report = names[0]
        if report is None:
            print(package, "no_reports")
            continue
        query = urllib.parse.urlencode({"pageSize": 10})
        status, data = request(
            f"https://firebasecrashlytics.googleapis.com/v1alpha/{report}?{query}",
            token=token,
        )
        # An app with no stored events lists the report names, then returns 404 for the empty result.
        if status == 404:
            print(package, "issues", 0, "report", report.rsplit("/", 1)[-1])
            continue
        if status != 200 or not isinstance(data, dict):
            raise SystemExit(f"api {status} {report} {redact(data)}")
        groups = data.get("groups") or []
        print(package, "issues", len(groups), "report", report.rsplit("/", 1)[-1])
        for group in groups:
            issue = group.get("issue") or {}
            metrics = (group.get("metrics") or [{}])[0]
            title = issue.get("title") or issue.get("id") or "issue"
            print(" ", issue.get("errorType"), title, "events", metrics.get("eventsCount"))
            any_issue = True
    if not any_issue:
        print("no_crash_issues")
    return 0


def save_token() -> int:
    token = sys.stdin.read().strip()
    if not token or " " in token or len(token) < 20:
        raise SystemExit("paste one access token line on stdin")
    TOKEN_FILE.write_text(token + "\n", encoding="utf-8")
    try:
        os.chmod(TOKEN_FILE, 0o600)
    except OSError:
        pass
    print("token_saved", TOKEN_FILE.name)
    return 0


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("command", choices=("probe", "status", "crashes", "save-token"))
    args = parser.parse_args()
    started = time.time()
    if args.command == "probe":
        code = probe()
    elif args.command == "save-token":
        code = save_token()
    else:
        token = load_token()
        code = status_cmd(token) if args.command == "status" else crashes_cmd(token)
    print(f"elapsed_s {time.time() - started:.1f}")
    return code


if __name__ == "__main__":
    sys.exit(main())

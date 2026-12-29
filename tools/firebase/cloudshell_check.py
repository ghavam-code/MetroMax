"""Run inside an authorized Google Cloud Shell. Prints project, apps and Crashlytics issues.

Does not print the access token. Copy this file into Cloud Shell, or paste it, after:

    gcloud auth login --no-launch-browser
    gcloud config set project metromax-monitor
"""
from __future__ import annotations

import json
import subprocess
import urllib.error
import urllib.parse
import urllib.request

PROJECT_ID = "metromax-monitor"
PACKAGES = (
    "ir.metromax",
    "ir.metromax.admin",
    "ir.metromax.debug",
    "ir.metromax.admin.debug",
)


def token() -> str:
    value = subprocess.check_output(["gcloud", "auth", "print-access-token"], text=True).strip()
    if not value:
        raise SystemExit("Cloud Shell is not logged in. Run gcloud auth login --no-launch-browser")
    return value


def get(access: str, url: str, allow_missing: bool = False) -> dict | None:
    req = urllib.request.Request(
        url,
        headers={
            "Authorization": f"Bearer {access}",
            "x-goog-user-project": PROJECT_ID,
            "Accept": "application/json",
        },
    )
    try:
        with urllib.request.urlopen(req, timeout=30) as response:
            return json.loads(response.read().decode())
    except urllib.error.HTTPError as error:
        if allow_missing and error.code == 404:
            return None
        body = error.read().decode("utf-8", "replace")[:400]
        raise SystemExit(f"api {error.code} {url.split('.com', 1)[-1]} {body}") from error


def main() -> None:
    access = token()
    account = subprocess.check_output(["gcloud", "config", "get-value", "account"], text=True).strip()
    print("account", account)
    project = get(access, f"https://firebase.googleapis.com/v1beta1/projects/{PROJECT_ID}")
    print("project", project.get("projectId"), project.get("state"), project.get("displayName"))
    apps = get(access, f"https://firebase.googleapis.com/v1beta1/projects/{PROJECT_ID}/androidApps")
    found = []
    for app in apps.get("apps", []):
        package = app.get("packageName")
        app_id = app.get("appId")
        found.append(package)
        print("app", package, app_id, app.get("state"))
        parent = f"projects/{PROJECT_ID}/apps/{urllib.parse.quote(app_id, safe=':')}"
        listed = get(access, f"https://firebasecrashlytics.googleapis.com/v1alpha/{parent}/reports")
        names = [item.get("name", "") for item in listed.get("reports", [])]
        report = next((name for name in names if name.endswith("/topIssues") or name.endswith("/issues")), None)
        if report is None:
            print(" ", "no_reports", len(names))
            continue
        data = get(
            access,
            f"https://firebasecrashlytics.googleapis.com/v1alpha/{report}?pageSize=10",
            allow_missing=True,
        )
        # Empty apps list report names, then return 404 until the first event arrives.
        groups = [] if data is None else (data.get("groups") or [])
        print(" ", "issues", len(groups))
        for group in groups:
            issue = group.get("issue") or {}
            metrics = (group.get("metrics") or [{}])[0]
            print("  ", issue.get("errorType"), issue.get("title") or issue.get("id"), "events", metrics.get("eventsCount"))
    missing = [name for name in PACKAGES if name not in found]
    if missing:
        raise SystemExit("missing apps: " + ",".join(missing))
    print("ok")


if __name__ == "__main__":
    main()

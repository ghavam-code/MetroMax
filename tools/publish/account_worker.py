"""Run private account jobs from a top-level autocommit session.

--once handles a single job and returns. --serve keeps polling until the process
is signalled. Balance probes run only when the queue is empty, after a job result
has already been committed. The script never reads the project password file and
does not start unless a DSN is provided.
"""
import argparse
import json
import os
import signal
import sys
import time

LOCAL_HOSTS = {"", "localhost", "127.0.0.1", "::1"}
PROBE_LOCK = 8142104


def endpoint(dsn: str) -> str:
    """Use libpq's parser for URIs, quoted keywords and IPv6."""
    from psycopg.conninfo import conninfo_to_dict
    fields = conninfo_to_dict(dsn)
    return fields.get("host") or fields.get("hostaddr") or os.environ.get(
        "PGHOST") or os.environ.get("PGHOSTADDR") or ""


def remote(dsn: str) -> bool:
    from psycopg.conninfo import conninfo_to_dict
    fields = conninfo_to_dict(dsn)
    hosts = [endpoint(dsn), fields.get("hostaddr", ""), os.environ.get("PGHOSTADDR", "")]
    return any(host not in LOCAL_HOSTS for value in hosts for host in value.split(",")) or bool(
        fields.get("service") or os.environ.get("PGSERVICE"))


def refuse_hosted(dsn: str, allow_remote: bool) -> str | None:
    if not allow_remote and remote(dsn):
        return "میزبان میزبانی‌شده رد شد. فعال‌سازی روی سرور واقعی مجوز جدا می‌خواهد."
    return None


def ssl_args(dsn: str) -> dict:
    """Remote sessions verify the server certificate. A local socket may stay unverified."""
    if remote(dsn):
        from psycopg.conninfo import conninfo_to_dict
        fields = conninfo_to_dict(dsn)
        if fields.get("sslmode", "verify-full") != "verify-full":
            raise ValueError("remote connection requires verify-full")
        args = {"sslmode": "verify-full"}
        root = os.environ.get("METROMAX_WORKER_SSLROOT", "")
        if root:
            args["sslrootcert"] = root
        return args
    return {"sslmode": "prefer"}


def next_delay(failures: int) -> float:
    return float(min(60, 2 ** min(max(failures, 0), 6)))


def should_sleep(health: dict) -> bool:
    """A halted worker must not spin on a queue it is not allowed to drain."""
    if health.get("halted"):
        return True
    return int(health.get("queued") or 0) == 0


def connect(dsn: str):
    import psycopg
    return psycopg.connect(dsn, autocommit=True, connect_timeout=10, **ssl_args(dsn))


def _health(cur) -> dict:
    cur.execute("select metromax_private.worker_health()")
    row = cur.fetchone()[0]
    return row if isinstance(row, dict) else json.loads(row)


def _queued(cur) -> int:
    return int(_health(cur).get("queued", 0))


def run_job(conn) -> None:
    with conn.cursor() as cur:
        cur.execute("call metromax_private.run_account_job()")


def probe_if_idle(conn) -> None:
    with conn.cursor() as cur:
        if _queued(cur):
            return
        cur.execute("select pg_try_advisory_lock(%s)", (PROBE_LOCK,))
        if not cur.fetchone()[0]:
            return
        try:
            cur.execute("call metromax_private.probe_account_balances()")
        finally:
            cur.execute("select pg_advisory_unlock(%s)", (PROBE_LOCK,))


def report(state: str, detail: dict | None = None) -> None:
    body = {"state": state}
    if detail:
        body.update({key: detail[key] for key in ("queued", "dispatching", "unknown", "halted") if key in detail})
    print(json.dumps(body, ensure_ascii=False), flush=True)


def serve(dsn: str, poll: float, stop) -> None:
    failures = 0
    while not stop():
        try:
            with connect(dsn) as conn:
                failures = 0
                while not stop():
                    run_job(conn)
                    with conn.cursor() as cur:
                        health = _health(cur)
                    if should_sleep(health):
                        report("halted" if health.get("halted") else "idle", health)
                        if not health.get("halted"):
                            probe_if_idle(conn)
                        if stop():
                            break
                        time.sleep(poll)
        except Exception as exc:
            failures += 1
            print(json.dumps({"state": "reconnect", "error": type(exc).__name__}, ensure_ascii=False), flush=True)
            time.sleep(next_delay(failures))


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--once", action="store_true")
    parser.add_argument("--serve", action="store_true")
    parser.add_argument("--allow-remote", action="store_true")
    parser.add_argument("--poll", type=float, default=float(os.environ.get("METROMAX_WORKER_POLL", "2")))
    args = parser.parse_args(argv)
    dsn = os.environ.get("METROMAX_WORKER_DSN", "")
    if not dsn or args.once == args.serve:
        print("عامل اجرا نشد. METROMAX_WORKER_DSN و یکی از --once یا --serve لازم است.")
        return 2
    try:
        refused = refuse_hosted(dsn, args.allow_remote)
        ssl_args(dsn)
    except Exception as exc:
        report("invalid_connection")
        return 2
    if refused:
        print(refused)
        return 2
    if args.once:
        try:
            with connect(dsn) as conn:
                run_job(conn)
        except Exception as exc:
            print(json.dumps({"state": "failed", "error": type(exc).__name__}), flush=True)
            return 1
        print(json.dumps({"state": "once"}, ensure_ascii=False))
        return 0
    stopped = False

    def stop() -> bool:
        return stopped

    def request_stop(signum, _frame) -> None:
        nonlocal stopped
        stopped = True
        print(json.dumps({"state": "stopping", "signal": signum}), flush=True)

    signal.signal(signal.SIGINT, request_stop)
    if hasattr(signal, "SIGTERM"):
        signal.signal(signal.SIGTERM, request_stop)
    if hasattr(signal, "SIGBREAK"):
        signal.signal(signal.SIGBREAK, request_stop)
    serve(dsn, max(args.poll, 0.2), stop)
    report("stopped")
    return 0


if __name__ == "__main__":
    sys.exit(main())

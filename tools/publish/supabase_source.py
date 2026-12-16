"""Read-only connection to the old Supabase Postgres (for one-shot migrate/probe). Not used by day-to-day tools."""
from __future__ import annotations

import os
import re
import sys
from pathlib import Path

import psycopg

REPO = Path(__file__).resolve().parents[2]
ROOT_CA = Path(__file__).resolve().parent / "supabase-root-2021.crt"
HOST = "aws-1-ap-south-1.pooler.supabase.com"
PORT = 5432
DB = "postgres"
USER = "postgres.dhdfumrmiymbyfdnlois"


def password() -> str:
    for line in (REPO / "database-connection.txt").read_text(encoding="utf-8").splitlines():
        match = re.match(r"\s*password\s*[:=]\s*(\S+)", line, re.IGNORECASE)
        if match:
            return match.group(1)
    sys.exit("no password in database-connection.txt")


def connect():
    """Supabase connection with verify-full; password from env or database-connection.txt."""
    secret = os.environ.get("SUPABASE_SOURCE_PASSWORD") or password()
    return psycopg.connect(
        host=HOST,
        port=PORT,
        dbname=DB,
        user=USER,
        password=secret,
        sslmode="verify-full",
        sslrootcert=str(ROOT_CA),
        connect_timeout=30,
    )

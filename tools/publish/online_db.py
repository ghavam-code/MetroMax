"""The one connection to the owner's online database (Supabase PostgreSQL) that every tool in tools/publish uses.

The address is not a secret; the password is, so it only comes from the environment (SUPABASE_PASSWORD, read from the
owner's local database-connection.txt, never from source code). The SQLite master database of the PC tools is a
different thing: metro_tools/db.py.
"""
import os
from pathlib import Path
import sys

import psycopg

HOST = "aws-1-ap-south-1.pooler.supabase.com"
# Supabase's own root for database connections (taken from the live chain on 2026-12-04; SHA-256 fingerprint
# 80:70:25:AD:50:D4:ED:21:9D:2C:9C:7D:29:9C:00:4F:82:4E:B0:0C:F7:F6:5A:FE:F6:07:D0:7B:72:E6:CA:FA, the same file as the
# dashboard's Database > SSL "Download certificate"). Public, not a secret. Valid until 2031-04-26.
ROOT_CA = Path(__file__).resolve().parent / "supabase-root-2021.crt"
PORT = 5432
DB = "postgres"
USER = "postgres.dhdfumrmiymbyfdnlois"


def connect():
    """An open connection (use it as a context manager); stops with a clear message when the password is not set."""
    password = os.environ.get("SUPABASE_PASSWORD")
    if not password:
        sys.exit("set SUPABASE_PASSWORD first")
    # verify-full: encrypted AND the server proven to be Supabase's (its certificate chains to Supabase Root 2021 CA and
    # names this host), so nobody on the network can read the password or the data in between.
    return psycopg.connect(host=HOST, port=PORT, dbname=DB, user=USER, password=password, sslmode="verify-full",
                           sslrootcert=str(ROOT_CA), connect_timeout=15)

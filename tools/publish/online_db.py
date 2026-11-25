"""The one connection to the owner's online database (Supabase PostgreSQL) that every tool in tools/publish uses.

The address is not a secret; the password is, so it only comes from the environment (SUPABASE_PASSWORD, read from the
owner's local database-connection.txt, never from source code). The SQLite master database of the PC tools is a
different thing: metro_tools/db.py.
"""
import os
import sys

import psycopg

HOST = "aws-1-ap-south-1.pooler.supabase.com"
PORT = 5432
DB = "postgres"
USER = "postgres.dhdfumrmiymbyfdnlois"


def connect():
    """An open connection (use it as a context manager); stops with a clear message when the password is not set."""
    password = os.environ.get("SUPABASE_PASSWORD")
    if not password:
        sys.exit("set SUPABASE_PASSWORD first")
    return psycopg.connect(host=HOST, port=PORT, dbname=DB, user=USER, password=password, sslmode="require", connect_timeout=15)

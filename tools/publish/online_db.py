"""The one connection to the owner's online database (Arvan Cloud PostgreSQL) that every tool in tools/publish uses.

The address is not a secret; the password is, so it only comes from the environment (ONLINE_DB_PASSWORD, or the
legacy name SUPABASE_PASSWORD). with_password.py reads it from database_abraarvan.txt. The SQLite master database
of the PC tools is a different thing: metro_tools/db.py.
"""
from __future__ import annotations

import os
import re
import sys
from pathlib import Path

import psycopg

REPO = Path(__file__).resolve().parents[2]
ARVAN_SECRETS = REPO / "database_abraarvan.txt"


def _arvan_field(label: str) -> str:
    """Read the line after a label like 'Host:' from database_abraarvan.txt."""
    lines = [line.strip() for line in ARVAN_SECRETS.read_text(encoding="utf-8").splitlines()]
    for i, line in enumerate(lines):
        if line == label and i + 1 < len(lines):
            return lines[i + 1]
    sys.exit(f"missing {label} in database_abraarvan.txt")


HOST = _arvan_field("Host:") if ARVAN_SECRETS.is_file() else ""
PORT = int(_arvan_field("Port:")) if ARVAN_SECRETS.is_file() else 5432
DB = _arvan_field("Database:") if ARVAN_SECRETS.is_file() else "default"
USER = _arvan_field("User:") if ARVAN_SECRETS.is_file() else "base-user"
# Kept so older scripts that imported ROOT_CA still import; Arvan has no verify-full CA here.
ROOT_CA = Path(__file__).resolve().parent / "supabase-root-2021.crt"


def connect():
    """An open connection (use as a context manager). Password from the environment only."""
    password = os.environ.get("ONLINE_DB_PASSWORD") or os.environ.get("SUPABASE_PASSWORD")
    if not password:
        sys.exit("set ONLINE_DB_PASSWORD first (or run via with_password.py)")
    if not HOST:
        sys.exit("database_abraarvan.txt missing; cannot resolve Arvan host")
    # Arvan DBaaS currently rejects sslmode=require ("server does not support SSL").
    return psycopg.connect(
        host=HOST,
        port=PORT,
        dbname=DB,
        user=USER,
        password=password,
        sslmode="prefer",
        connect_timeout=20,
    )

"""Security, validation, and confinement helpers for KasirKu POS Flask backend."""

import hmac
import os
import re
import sqlite3
from typing import Iterable, Tuple

SQLITE_MAGIC = b"SQLite format 3\x00"
IDENTIFIER_RE = re.compile(r"^[A-Za-z_][A-Za-z0-9_]*$")
REQUIRED_KASIRKU_TABLES = frozenset(
    {"products", "sales", "cashboxes", "operators", "store_settings"}
)
FORBIDDEN_READ_TOKENS = frozenset(
    {
        "INSERT",
        "UPDATE",
        "DELETE",
        "DROP",
        "ALTER",
        "CREATE",
        "ATTACH",
        "DETACH",
        "VACUUM",
        "REINDEX",
        "REPLACE",
    }
)


def is_bearer_authorized(auth_header: str, expected_token: str) -> bool:
    """Verify Authorization: Bearer <token> using constant-time comparison."""
    token = (expected_token or "").strip()
    if not token:
        return False
    if not auth_header or not auth_header.startswith("Bearer "):
        return False
    provided = auth_header[7:].strip()
    if not provided:
        return False
    return hmac.compare_digest(provided.encode("utf-8"), token.encode("utf-8"))


def is_valid_identifier(name: str) -> bool:
    return bool(IDENTIFIER_RE.match((name or "").strip()))


def strip_leading_sql_comments(sql: str) -> str:
    idx = 0
    length = len(sql)
    while idx < length:
        while idx < length and sql[idx].isspace():
            idx += 1
        if idx + 1 < length and sql[idx : idx + 2] == "--":
            nl = sql.find("\n", idx + 2)
            idx = length if nl == -1 else nl + 1
        elif idx + 1 < length and sql[idx : idx + 2] == "/*":
            end = sql.find("*/", idx + 2)
            idx = length if end == -1 else end + 2
        else:
            break
    return sql[idx:]


def is_read_only_sql(sql: str) -> bool:
    """Allow only a single read-only SQL statement (SELECT, WITH, PRAGMA, EXPLAIN)."""
    if not isinstance(sql, str):
        return False
    stripped = strip_leading_sql_comments(sql).strip()
    if not stripped:
        return False
    without_trailing_semi = stripped[:-1].rstrip() if stripped.endswith(";") else stripped
    if ";" in without_trailing_semi:
        return False
    match = re.match(r"^([A-Za-z_]+)", without_trailing_semi)
    if not match:
        return False
    first_token = match.group(1).upper()
    if first_token not in {"SELECT", "WITH", "PRAGMA", "EXPLAIN"}:
        return False
    # Reject mutating keywords even inside CTEs
    tokens = set(re.findall(r"\b[A-Za-z_]+\b", without_trailing_semi.upper()))
    if tokens & FORBIDDEN_READ_TOKENS:
        return False
    return True


def resolve_confined_path(base_dir: str, target_path: str) -> str:
    """Ensure target_path stays within base_dir when a relative path is supplied."""
    base_real = os.path.realpath(base_dir)
    target_real = os.path.realpath(
        target_path if os.path.isabs(target_path) else os.path.join(base_real, target_path)
    )
    if target_real != base_real and not target_real.startswith(base_real + os.sep):
        raise ValueError("Path keluar dari direktori yang diizinkan")
    return target_real


def validate_uploaded_sqlite(file_path: str) -> Tuple[bool, str, Iterable[str]]:
    """Verify uploaded SQLite header, integrity, and required KasirKu POS tables."""
    if not os.path.isfile(file_path) or os.path.getsize(file_path) < 100:
        return False, "Ukuran file SQLite terlalu kecil atau tidak ditemukan", ()

    with open(file_path, "rb") as fp:
        header = fp.read(16)
    if header != SQLITE_MAGIC:
        return False, "File bukan database SQLite yang valid", ()

    conn = None
    try:
        conn = sqlite3.connect(f"file:{file_path}?mode=ro", uri=True)
        chk = conn.execute("PRAGMA quick_check(1)").fetchone()
        if not chk or str(chk[0]).lower() != "ok":
            return False, "File SQLite rusak atau korup", ()

        rows = conn.execute(
            "SELECT name FROM sqlite_master WHERE type='table' "
            "AND name NOT LIKE 'sqlite_%' AND name NOT LIKE 'android_metadata'"
        ).fetchall()
        table_names = {str(r[0]).lower() for r in rows}
        missing = sorted(REQUIRED_KASIRKU_TABLES - table_names)
        if missing:
            return (
                False,
                f"Struktur tabel tidak lengkap untuk KasirKu POS (kurang: {', '.join(missing)})",
                (),
            )
        return True, "OK", sorted(table_names)
    except sqlite3.Error:
        return False, "Gagal membaca file database SQLite", ()
    finally:
        if conn is not None:
            conn.close()

"""Database access layer and atomic POS operations for KasirKu POS Flask backend."""

from contextlib import contextmanager
import csv
from datetime import datetime, timedelta
import errno
import io
import os
import re
import shutil
import sqlite3
import tempfile
import time
from typing import Any, Dict, List, Optional, Tuple

from schema import SCHEMA_SQL
from security import is_read_only_sql, is_valid_identifier, validate_uploaded_sqlite


def row_to_dict(row: sqlite3.Row) -> Dict[str, Any]:
    return {k: row[k] for k in row.keys()}


@contextmanager
def open_ro_connection(db_path: str):
    real_path = os.path.realpath(db_path)
    conn = sqlite3.connect(f"file:{real_path}?mode=ro", uri=True, timeout=15.0)
    conn.row_factory = sqlite3.Row
    try:
        yield conn
    finally:
        conn.close()


@contextmanager
def open_rw_connection(db_path: str):
    real_path = os.path.realpath(db_path)
    parent = os.path.dirname(real_path)
    if parent:
        os.makedirs(parent, exist_ok=True)
    conn = sqlite3.connect(real_path, timeout=20.0, isolation_level=None)
    conn.row_factory = sqlite3.Row
    conn.execute("PRAGMA foreign_keys = ON")
    try:
        yield conn
    finally:
        conn.close()


def ensure_db_initialized(db_path: str) -> None:
    """Create schema and minimal catalog defaults if database file does not exist yet."""
    real_path = os.path.realpath(db_path)
    parent = os.path.dirname(real_path)
    if parent:
        os.makedirs(parent, exist_ok=True)

    with open_rw_connection(real_path) as conn:
        conn.executescript(SCHEMA_SQL)
        settings_count = conn.execute("SELECT COUNT(*) FROM store_settings").fetchone()[0]
        if settings_count == 0:
            conn.execute("INSERT INTO store_settings (id) VALUES (1)")
        if conn.execute("SELECT COUNT(*) FROM categories").fetchone()[0] == 0:
            conn.execute("INSERT INTO categories (name, colorHex) VALUES (?, ?)", ("Umum", "#0B6E4F"))
        if conn.execute("SELECT COUNT(*) FROM price_levels").fetchone()[0] == 0:
            conn.execute(
                "INSERT INTO price_levels (name, discountPercent, description) VALUES (?, ?, ?)",
                ("Umum", 0.0, "Harga jual reguler"),
            )
        if conn.execute("SELECT COUNT(*) FROM cashboxes").fetchone()[0] == 0:
            conn.executemany(
                "INSERT INTO cashboxes (name, type, balance, accountNumber) VALUES (?, ?, ?, ?)",
                [
                    ("Laci Kasir (Tunai)", "TUNAI", 0, "-"),
                    ("Rekening Bank", "BANK", 0, "-"),
                    ("QRIS / E-Wallet", "EWALLET", 0, "-"),
                ],
            )
        if conn.execute("SELECT COUNT(*) FROM customers").fetchone()[0] == 0:
            conn.execute(
                "INSERT INTO customers (name, phone, address, priceLevelId, notes) VALUES (?, ?, ?, ?, ?)",
                ("Pelanggan Umum", "", "", 1, "Walk-in"),
            )


def checkpoint_wal(db_path: str) -> None:
    if not os.path.isfile(db_path):
        return
    with open_rw_connection(db_path) as conn:
        conn.execute("PRAGMA wal_checkpoint(TRUNCATE)")


def create_consistent_snapshot(db_path: str) -> str:
    """Copy a consistent SQLite snapshot to a temporary file for safe downloading."""
    ensure_db_initialized(db_path)
    checkpoint_wal(db_path)
    fd, tmp_path = tempfile.mkstemp(prefix="kasirku_dl_", suffix=".db")
    os.close(fd)
    shutil.copy2(db_path, tmp_path)
    return tmp_path


def replace_database_atomically(db_path: str, uploaded_tmp_path: str) -> List[str]:
    ok, msg, tables = validate_uploaded_sqlite(uploaded_tmp_path)
    if not ok:
        raise ValueError(msg)

    real_path = os.path.realpath(db_path)
    parent = os.path.dirname(real_path)
    if parent:
        os.makedirs(parent, exist_ok=True)

    if os.path.isfile(real_path):
        checkpoint_wal(real_path)
        shutil.copy2(real_path, real_path + ".bak")

    try:
        os.replace(uploaded_tmp_path, real_path)
    except OSError as err:
        if err.errno != errno.EXDEV:
            raise
        fd, same_fs_tmp = tempfile.mkstemp(prefix=".kasirku_swap_", suffix=".db", dir=parent or ".")
        os.close(fd)
        try:
            shutil.copy2(uploaded_tmp_path, same_fs_tmp)
            os.replace(same_fs_tmp, real_path)
        finally:
            if os.path.exists(same_fs_tmp):
                try:
                    os.remove(same_fs_tmp)
                except OSError:
                    pass
    for suffix in ("-wal", "-shm"):
        sidecar = real_path + suffix
        if os.path.exists(sidecar):
            os.remove(sidecar)
    return list(tables)


def inspect_tables(db_path: str) -> List[Dict[str, Any]]:
    ensure_db_initialized(db_path)
    with open_ro_connection(db_path) as conn:
        rows = conn.execute(
            "SELECT name FROM sqlite_master WHERE type='table' "
            "AND name NOT LIKE 'sqlite_%' AND name NOT LIKE 'android_metadata' "
            "ORDER BY name ASC"
        ).fetchall()
        result: List[Dict[str, Any]] = []
        for row in rows:
            name = str(row["name"])
            if is_valid_identifier(name):
                cnt = conn.execute(f'SELECT COUNT(*) FROM "{name}"').fetchone()[0]
                result.append({"name": name, "rows": int(cnt)})
        return result


def run_read_only_query(db_path: str, sql: str, max_rows: int = 200) -> Dict[str, Any]:
    if not is_read_only_sql(sql):
        raise ValueError("Hanya query baca (SELECT, WITH, PRAGMA, EXPLAIN) 1 pernyataan yang diizinkan")
    ensure_db_initialized(db_path)
    clean_sql = sql.strip().rstrip(";").strip()
    limit = max(1, min(int(max_rows), 500))
    with open_ro_connection(db_path) as conn:
        cur = conn.execute(clean_sql)
        cols = [d[0] for d in (cur.description or [])]
        raw_rows = cur.fetchmany(limit)
        rows = [
            [None if v is None else (f"<BLOB {len(v)}B>" if isinstance(v, (bytes, bytearray)) else v) for v in r]
            for r in raw_rows
        ]
        return {"columns": cols, "rows": rows}


def get_dashboard_summary(db_path: str) -> Dict[str, Any]:
    ensure_db_initialized(db_path)
    now_dt = datetime.now()
    day_start = int(datetime(now_dt.year, now_dt.month, now_dt.day).timestamp() * 1000)

    with open_ro_connection(db_path) as conn:
        today_row = conn.execute(
            "SELECT COALESCE(SUM(total), 0) AS revenue, COUNT(*) AS tx_count "
            "FROM sales WHERE timestamp >= ? AND status != 'RETUR_PENUH'",
            (day_start,),
        ).fetchone()
        total_cash = conn.execute("SELECT COALESCE(SUM(balance), 0) FROM cashboxes").fetchone()[0]
        total_piutang = conn.execute(
            "SELECT COALESCE(SUM(MAX(totalAmount - paidAmount, 0)), 0) "
            "FROM debts_receivables WHERE type = 'PIUTANG'"
        ).fetchone()[0]
        total_hutang = conn.execute(
            "SELECT COALESCE(SUM(MAX(totalAmount - paidAmount, 0)), 0) "
            "FROM debts_receivables WHERE type = 'HUTANG'"
        ).fetchone()[0]
        low_stock_count = conn.execute(
            "SELECT COUNT(*) FROM products WHERE isActive = 1 AND stock <= minStock"
        ).fetchone()[0]
        product_count = conn.execute("SELECT COUNT(*) FROM products WHERE isActive = 1").fetchone()[0]

    return {
        "todayRevenue": int(today_row["revenue"]),
        "todayTransactions": int(today_row["tx_count"]),
        "totalCashBalance": int(total_cash),
        "totalPiutang": int(total_piutang),
        "totalHutang": int(total_hutang),
        "lowStockCount": int(low_stock_count),
        "activeProductCount": int(product_count),
    }


def list_products(db_path: str, search: str = "", category_id: Optional[int] = None) -> List[Dict[str, Any]]:
    ensure_db_initialized(db_path)
    sql = "SELECT * FROM products WHERE isActive = 1"
    params: List[Any] = []
    if category_id is not None:
        sql += " AND categoryId = ?"
        params.append(int(category_id))
    if search.strip():
        like = f"%{search.strip()}%"
        sql += " AND (name LIKE ? OR barcode LIKE ? OR sku LIKE ?)"
        params.extend([like, like, like])
    sql += " ORDER BY name ASC"
    with open_ro_connection(db_path) as conn:
        return [row_to_dict(r) for r in conn.execute(sql, params).fetchall()]


def save_product(db_path: str, payload: Dict[str, Any], product_id: Optional[int] = None) -> Dict[str, Any]:
    ensure_db_initialized(db_path)
    name = str(payload.get("name", "")).strip()
    if not name:
        raise ValueError("Nama produk wajib diisi")
    barcode = str(payload.get("barcode", "")).strip()
    sku = str(payload.get("sku", "")).strip()
    category_id = int(payload.get("categoryId", 1))
    buy_price = max(0, int(payload.get("buyPrice", 0)))
    sell_price = max(0, int(payload.get("sellPrice", 0)))
    stock = int(payload.get("stock", 0))
    min_stock = max(0, int(payload.get("minStock", 5)))
    unit = str(payload.get("unit", "Pcs")).strip() or "Pcs"
    color_tag = str(payload.get("colorTag", "#0B6E4F")).strip() or "#0B6E4F"
    is_active = 1 if bool(payload.get("isActive", True)) else 0

    with open_rw_connection(db_path) as conn:
        conn.execute("BEGIN IMMEDIATE")
        try:
            if product_id is not None:
                cur = conn.execute(
                    """
                    UPDATE products
                    SET barcode = ?, sku = ?, name = ?, categoryId = ?, buyPrice = ?,
                        sellPrice = ?, stock = ?, minStock = ?, unit = ?, colorTag = ?, isActive = ?
                    WHERE id = ?
                    """,
                    (
                        barcode,
                        sku,
                        name,
                        category_id,
                        buy_price,
                        sell_price,
                        stock,
                        min_stock,
                        unit,
                        color_tag,
                        is_active,
                        int(product_id),
                    ),
                )
                if cur.rowcount == 0:
                    raise LookupError("Produk tidak ditemukan")
                saved_id = int(product_id)
            else:
                cur = conn.execute(
                    """
                    INSERT INTO products
                    (barcode, sku, name, categoryId, buyPrice, sellPrice, stock, minStock, unit, colorTag, isActive)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """,
                    (
                        barcode,
                        sku,
                        name,
                        category_id,
                        buy_price,
                        sell_price,
                        stock,
                        min_stock,
                        unit,
                        color_tag,
                        is_active,
                    ),
                )
                saved_id = int(cur.lastrowid)
            row = conn.execute("SELECT * FROM products WHERE id = ?", (saved_id,)).fetchone()
            conn.execute("COMMIT")
            return row_to_dict(row)
        except Exception:
            conn.execute("ROLLBACK")
            raise


def delete_product(db_path: str, product_id: int) -> None:
    ensure_db_initialized(db_path)
    with open_rw_connection(db_path) as conn:
        conn.execute("BEGIN IMMEDIATE")
        try:
            cur = conn.execute("DELETE FROM products WHERE id = ?", (int(product_id),))
            if cur.rowcount == 0:
                raise LookupError("Produk tidak ditemukan")
            conn.execute("COMMIT")
        except Exception:
            conn.execute("ROLLBACK")
            raise


def create_sale_transaction(db_path: str, payload: Dict[str, Any]) -> Dict[str, Any]:
    """Atomically process a POS checkout sale, deduct stock, update cashbox or record piutang."""
    ensure_db_initialized(db_path)
    items_input = payload.get("items")
    if not isinstance(items_input, list) or len(items_input) == 0:
        raise ValueError("Item transaksi tidak boleh kosong")

    payment_method = str(payload.get("paymentMethod", "TUNAI")).strip().upper()
    if payment_method not in {"TUNAI", "QRIS", "TRANSFER", "TEMPO"}:
        raise ValueError("Metode pembayaran tidak valid")

    cashbox_id = int(payload.get("cashboxId", 1))
    customer_id = payload.get("customerId")
    customer_name = str(payload.get("customerName", "Pelanggan Umum")).strip() or "Pelanggan Umum"
    customer_phone = str(payload.get("customerPhone", "")).strip()
    price_level_name = str(payload.get("priceLevelName", "Umum")).strip() or "Umum"
    discount_pkg_name = str(payload.get("discountPackageName", "")).strip()
    discount_amount = max(0, int(payload.get("discountAmount", 0)))
    paid_amount = max(0, int(payload.get("paidAmount", 0)))
    operator_name = str(payload.get("operatorName", "Kasir")).strip() or "Kasir"
    notes = str(payload.get("notes", "")).strip()
    now_ms = int(time.time() * 1000)

    with open_rw_connection(db_path) as conn:
        conn.execute("BEGIN IMMEDIATE")
        try:
            settings_row = conn.execute("SELECT * FROM store_settings WHERE id = 1").fetchone()
            tax_pct = float(settings_row["taxPercent"]) if settings_row else 0.0
            queue_prefix = str(settings_row["queuePrefix"]) if settings_row else "A"
            today_str = datetime.now().strftime("%Y-%m-%d")

            last_date = str(settings_row["lastQueueDate"]) if settings_row else ""
            auto_reset = bool(settings_row["autoResetQueueDaily"]) if settings_row else True
            cur_q = int(settings_row["currentQueueNumber"]) if settings_row else 0
            next_q = 1 if (auto_reset and last_date != today_str) else cur_q + 1
            queue_no = f"{queue_prefix}-{next_q:03d}"
            #queue_no = f"{queue_prefix}{next_q:03d}"

            cashbox_row = conn.execute("SELECT * FROM cashboxes WHERE id = ?", (cashbox_id,)).fetchone()
            if cashbox_row is None:
                raise ValueError("Cashbox tidak ditemukan")

            resolved_items: List[Dict[str, Any]] = []
            subtotal = 0
            for raw_item in items_input:
                pid = int(raw_item.get("productId", 0))
                qty = int(raw_item.get("qty", 0))
                if pid <= 0 or qty <= 0:
                    raise ValueError("productId dan qty wajib bernilai positif")
                prod = conn.execute("SELECT * FROM products WHERE id = ? AND isActive = 1", (pid,)).fetchone()
                if prod is None:
                    raise LookupError(f"Produk ID {pid} tidak ditemukan")
                if int(prod["stock"]) < qty:
                    raise ValueError(f"Stok {prod['name']} tidak mencukupi (tersisa {prod['stock']})")
                unit_price = int(raw_item.get("unitPrice", prod["sellPrice"]))
                if unit_price < 0:
                    raise ValueError("Harga satuan tidak valid")
                line_sub = unit_price * qty
                subtotal += line_sub
                resolved_items.append(
                    {
                        "product": prod,
                        "qty": qty,
                        "unitPrice": unit_price,
                        "costPrice": int(prod["buyPrice"]),
                        "subtotal": line_sub,
                    }
                )

            effective_discount = min(discount_amount, subtotal)
            taxable = max(0, subtotal - effective_discount)
            tax_amount = int((taxable * tax_pct) / 100.0)
            total = taxable + tax_amount
            change_amount = max(0, paid_amount - total)
            is_tempo = payment_method == "TEMPO" or paid_amount < total
            status = "TEMPO" if is_tempo else "SELESAI"
            invoice_no = f"INV-{datetime.now().strftime('%y%m%d%H%M%S')}-{next_q:03d}"

            sale_cur = conn.execute(
                """
                INSERT INTO sales (
                    invoiceNo, queueNumber, customerId, customerName, customerPhone,
                    priceLevelName, discountPackageName, subtotal, discountAmount, taxAmount,
                    total, paidAmount, changeAmount, paymentMethod, cashboxId, operatorName,
                    status, notes, timestamp
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                (
                    invoice_no,
                    queue_no,
                    int(customer_id) if customer_id is not None else None,
                    customer_name,
                    customer_phone,
                    price_level_name,
                    discount_pkg_name,
                    subtotal,
                    effective_discount,
                    tax_amount,
                    total,
                    paid_amount,
                    change_amount,
                    payment_method,
                    cashbox_id,
                    operator_name,
                    status,
                    notes,
                    now_ms,
                ),
            )
            sale_id = int(sale_cur.lastrowid)

            for line in resolved_items:
                prod = line["product"]
                qty = line["qty"]
                new_stock = int(prod["stock"]) - qty
                conn.execute("UPDATE products SET stock = ? WHERE id = ?", (new_stock, prod["id"]))
                conn.execute(
                    """
                    INSERT INTO sale_items (
                        saleId, productId, productName, barcode, qty, returnedQty, unitPrice, costPrice, subtotal
                    ) VALUES (?, ?, ?, ?, ?, 0, ?, ?, ?)
                    """,
                    (
                        sale_id,
                        prod["id"],
                        prod["name"],
                        prod["barcode"],
                        qty,
                        line["unitPrice"],
                        line["costPrice"],
                        line["subtotal"],
                    ),
                )
                conn.execute(
                    """
                    INSERT INTO stock_movements (
                        productId, productName, type, qtyChange, stockAfter, note, timestamp
                    ) VALUES (?, ?, 'SALE', ?, ?, ?, ?)
                    """,
                    (prod["id"], prod["name"], -qty, new_stock, f"Penjualan {invoice_no}", now_ms),
                )

            cash_received = min(paid_amount, total)
            if cash_received > 0:
                new_bal = int(cashbox_row["balance"]) + cash_received
                conn.execute("UPDATE cashboxes SET balance = ? WHERE id = ?", (new_bal, cashbox_id))
                conn.execute(
                    """
                    INSERT INTO cash_flows (
                        cashboxId, cashboxName, type, category, amount, description, referenceNo, operatorName, timestamp
                    ) VALUES (?, ?, 'IN', 'PENJUALAN', ?, ?, ?, ?, ?)
                    """,
                    (
                        cashbox_id,
                        cashbox_row["name"],
                        cash_received,
                        f"Penjualan {invoice_no} ({customer_name})",
                        invoice_no,
                        operator_name,
                        now_ms,
                    ),
                )

            if is_tempo:
                debt_status = "CICILAN" if cash_received > 0 else "BELUM_LUNAS"
                conn.execute(
                    """
                    INSERT INTO debts_receivables (
                        type, partnerId, partnerName, partnerPhone, refInvoiceNo,
                        totalAmount, paidAmount, dueDate, status, notes, timestamp
                    ) VALUES ('PIUTANG', ?, ?, ?, ?, ?, ?, 0, ?, ?, ?)
                    """,
                    (
                        int(customer_id) if customer_id is not None else None,
                        customer_name,
                        customer_phone,
                        invoice_no,
                        total,
                        cash_received,
                        debt_status,
                        notes or "Penjualan Tempo",
                        now_ms,
                    ),
                )

            conn.execute(
                "UPDATE store_settings SET lastQueueDate = ?, currentQueueNumber = ? WHERE id = 1",
                (today_str, next_q),
            )
            sale_row = conn.execute("SELECT * FROM sales WHERE id = ?", (sale_id,)).fetchone()
            item_rows = conn.execute("SELECT * FROM sale_items WHERE saleId = ?", (sale_id,)).fetchall()
            conn.execute("COMMIT")
            result = row_to_dict(sale_row)
            result["items"] = [row_to_dict(i) for i in item_rows]
            return result
        except Exception:
            conn.execute("ROLLBACK")
            raise


def pay_debt_or_receivable(db_path: str, record_id: int, amount: int, cashbox_id: int, operator_name: str) -> Dict[str, Any]:
    ensure_db_initialized(db_path)
    if amount <= 0:
        raise ValueError("Nominal pembayaran harus lebih dari 0")
    now_ms = int(time.time() * 1000)

    with open_rw_connection(db_path) as conn:
        conn.execute("BEGIN IMMEDIATE")
        try:
            rec = conn.execute("SELECT * FROM debts_receivables WHERE id = ?", (int(record_id),)).fetchone()
            if rec is None:
                raise LookupError("Catatan hutang/piutang tidak ditemukan")
            box = conn.execute("SELECT * FROM cashboxes WHERE id = ?", (int(cashbox_id),)).fetchone()
            if box is None:
                raise ValueError("Cashbox tidak ditemukan")

            remaining = max(0, int(rec["totalAmount"]) - int(rec["paidAmount"]))
            applied = min(int(amount), remaining) if remaining > 0 else 0
            if applied <= 0:
                raise ValueError("Tagihan sudah lunas")

            new_paid = int(rec["paidAmount"]) + applied
            new_status = "LUNAS" if new_paid >= int(rec["totalAmount"]) else "CICILAN"
            conn.execute(
                "UPDATE debts_receivables SET paidAmount = ?, status = ? WHERE id = ?",
                (new_paid, new_status, int(record_id)),
            )

            is_receivable = str(rec["type"]).upper() == "PIUTANG"
            delta = applied if is_receivable else -applied
            flow_type = "IN" if is_receivable else "OUT"
            category = "PELUNASAN_PIUTANG" if is_receivable else "PELUNASAN_HUTANG"
            conn.execute("UPDATE cashboxes SET balance = balance + ? WHERE id = ?", (delta, int(cashbox_id)))
            conn.execute(
                """
                INSERT INTO cash_flows (
                    cashboxId, cashboxName, type, category, amount, description, referenceNo, operatorName, timestamp
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                (
                    int(cashbox_id),
                    box["name"],
                    flow_type,
                    category,
                    applied,
                    f"Pembayaran {str(rec['type']).lower()} {rec['partnerName']}",
                    rec["refInvoiceNo"],
                    operator_name or "Admin",
                    now_ms,
                ),
            )
            updated = conn.execute("SELECT * FROM debts_receivables WHERE id = ?", (int(record_id),)).fetchone()
            conn.execute("COMMIT")
            return row_to_dict(updated)
        except Exception:
            conn.execute("ROLLBACK")
            raise


def _extract_queue_seq(queue_number: str) -> int:
    trimmed = (queue_number or "").strip()
    if not trimmed:
        return -1
    tail = trimmed.rsplit("-", 1)[-1]
    digits = "".join(ch for ch in tail if ch.isdigit())
    if digits:
        return int(digits)
    all_digits = "".join(ch for ch in trimmed if ch.isdigit())
    return int(all_digits) if all_digits else -1


def _resolve_period_bounds(
    period: str,
    start_date: str = "",
    end_date: str = "",
) -> Tuple[str, Optional[int], Optional[int]]:
    clean_period = (period or "hari_ini").strip().lower()
    now_dt = datetime.now()

    if clean_period == "kustom" and (start_date or end_date):
        try:
            start_dt = datetime.strptime(start_date, "%Y-%m-%d") if start_date else datetime(2000, 1, 1)
            end_dt = datetime.strptime(end_date, "%Y-%m-%d") if end_date else now_dt
            if end_dt < start_dt:
                start_dt, end_dt = end_dt, start_dt
            end_exclusive = end_dt.replace(hour=0, minute=0, second=0, microsecond=0) + timedelta(days=1)
            return (
                "kustom",
                int(start_dt.replace(hour=0, minute=0, second=0, microsecond=0).timestamp() * 1000),
                int(end_exclusive.timestamp() * 1000),
            )
        except ValueError:
            clean_period = "hari_ini"

    if clean_period == "hari_ini":
        start_dt = datetime(now_dt.year, now_dt.month, now_dt.day)
        end_dt = start_dt + timedelta(days=1)
        return ("hari_ini", int(start_dt.timestamp() * 1000), int(end_dt.timestamp() * 1000))

    if clean_period == "bulan_ini":
        start_dt = datetime(now_dt.year, now_dt.month, 1)
        if now_dt.month == 12:
            end_dt = datetime(now_dt.year + 1, 1, 1)
        else:
            end_dt = datetime(now_dt.year, now_dt.month + 1, 1)
        return ("bulan_ini", int(start_dt.timestamp() * 1000), int(end_dt.timestamp() * 1000))

    if clean_period == "tahun_ini":
        start_dt = datetime(now_dt.year, 1, 1)
        end_dt = datetime(now_dt.year + 1, 1, 1)
        return ("tahun_ini", int(start_dt.timestamp() * 1000), int(end_dt.timestamp() * 1000))

    return ("semua", None, None)


def get_store_and_system_info(db_path: str) -> Dict[str, Any]:
    """Return comprehensive store profile, database health, inventory alerts, and cashboxes."""
    ensure_db_initialized(db_path)
    real_path = os.path.realpath(db_path)
    db_size_bytes = os.path.getsize(real_path) if os.path.isfile(real_path) else 0
    db_mtime_ms = int(os.path.getmtime(real_path) * 1000) if os.path.isfile(real_path) else 0

    tables = inspect_tables(real_path)
    total_rows = sum(int(t["rows"]) for t in tables)

    with open_ro_connection(real_path) as conn:
        settings_row = conn.execute("SELECT * FROM store_settings WHERE id = 1").fetchone()
        settings = row_to_dict(settings_row) if settings_row else {}
        cashboxes = [row_to_dict(r) for r in conn.execute("SELECT * FROM cashboxes ORDER BY id ASC").fetchall()]
        operators = [
            row_to_dict(r)
            for r in conn.execute(
                "SELECT id, name, username, role, isActive FROM operators ORDER BY id ASC"
            ).fetchall()
        ]
        low_stock_products = [
            row_to_dict(r)
            for r in conn.execute(
                "SELECT id, name, barcode, sku, stock, minStock, unit, sellPrice "
                "FROM products WHERE isActive = 1 AND stock <= minStock "
                "ORDER BY stock ASC, name ASC LIMIT 50"
            ).fetchall()
        ]
        counts = {
            "activeProducts": int(conn.execute("SELECT COUNT(*) FROM products WHERE isActive = 1").fetchone()[0]),
            "categories": int(conn.execute("SELECT COUNT(*) FROM categories").fetchone()[0]),
            "customers": int(conn.execute("SELECT COUNT(*) FROM customers").fetchone()[0]),
            "suppliers": int(conn.execute("SELECT COUNT(*) FROM suppliers").fetchone()[0]),
            "sales": int(conn.execute("SELECT COUNT(*) FROM sales").fetchone()[0]),
            "purchases": int(conn.execute("SELECT COUNT(*) FROM purchases").fetchone()[0]),
            "returns": int(conn.execute("SELECT COUNT(*) FROM returns").fetchone()[0]),
            "openDebts": int(
                conn.execute("SELECT COUNT(*) FROM debts_receivables WHERE status != 'LUNAS'").fetchone()[0]
            ),
        }

    return {
        "store": settings,
        "database": {
            "fileName": os.path.basename(real_path),
            "sizeBytes": int(db_size_bytes),
            "sizeKb": round(db_size_bytes / 1024.0, 1),
            "lastModifiedMs": db_mtime_ms,
            "sqliteVersion": sqlite3.sqlite_version,
            "tableCount": len(tables),
            "totalRows": total_rows,
            "tables": tables,
        },
        "counts": counts,
        "cashboxes": cashboxes,
        "operators": operators,
        "lowStockProducts": low_stock_products,
    }


def get_sales_and_profit_report(
    db_path: str,
    period: str = "hari_ini",
    search: str = "",
    start_date: str = "",
    end_date: str = "",
) -> Dict[str, Any]:
    """Build complete daily/period sales, profit, top-selling, payment, and queue-sorted invoice report."""
    ensure_db_initialized(db_path)
    resolved_period, start_ms, end_ms = _resolve_period_bounds(period, start_date, end_date)
    q = (search or "").strip().lower()

    with open_ro_connection(db_path) as conn:
        if start_ms is not None and end_ms is not None:
            sales_rows = conn.execute(
                "SELECT * FROM sales WHERE timestamp >= ? AND timestamp < ?",
                (start_ms, end_ms),
            ).fetchall()
            expense_total = int(
                conn.execute(
                    "SELECT COALESCE(SUM(amount), 0) FROM cash_flows "
                    "WHERE timestamp >= ? AND timestamp < ? "
                    "AND category IN ('PENGELUARAN_UMUM', 'PENGELUARAN_PENGIRIMAN')",
                    (start_ms, end_ms),
                ).fetchone()[0]
            )
            purchase_total = int(
                conn.execute(
                    "SELECT COALESCE(SUM(total), 0) FROM purchases WHERE timestamp >= ? AND timestamp < ?",
                    (start_ms, end_ms),
                ).fetchone()[0]
            )
        else:
            sales_rows = conn.execute("SELECT * FROM sales").fetchall()
            expense_total = int(
                conn.execute(
                    "SELECT COALESCE(SUM(amount), 0) FROM cash_flows "
                    "WHERE category IN ('PENGELUARAN_UMUM', 'PENGELUARAN_PENGIRIMAN')"
                ).fetchone()[0]
            )
            purchase_total = int(
                conn.execute("SELECT COALESCE(SUM(total), 0) FROM purchases").fetchone()[0]
            )

        all_sales = [row_to_dict(r) for r in sales_rows]
        sale_ids = [int(s["id"]) for s in all_sales]
        items_by_sale: Dict[int, List[Dict[str, Any]]] = {}
        if sale_ids:
            placeholders = ",".join("?" for _ in sale_ids)
            item_rows = conn.execute(
                f"SELECT * FROM sale_items WHERE saleId IN ({placeholders}) ORDER BY id ASC",
                sale_ids,
            ).fetchall()
            for row in item_rows:
                d = row_to_dict(row)
                items_by_sale.setdefault(int(d["saleId"]), []).append(d)

        total_cash = int(conn.execute("SELECT COALESCE(SUM(balance), 0) FROM cashboxes").fetchone()[0])
        total_piutang = int(
            conn.execute(
                "SELECT COALESCE(SUM(MAX(totalAmount - paidAmount, 0)), 0) "
                "FROM debts_receivables WHERE type = 'PIUTANG'"
            ).fetchone()[0]
        )
        total_hutang = int(
            conn.execute(
                "SELECT COALESCE(SUM(MAX(totalAmount - paidAmount, 0)), 0) "
                "FROM debts_receivables WHERE type = 'HUTANG'"
            ).fetchone()[0]
        )
        cashboxes = [row_to_dict(r) for r in conn.execute("SELECT * FROM cashboxes ORDER BY id ASC").fetchall()]
        recent_cashflows = [
            row_to_dict(r)
            for r in conn.execute("SELECT * FROM cash_flows ORDER BY timestamp DESC LIMIT 25").fetchall()
        ]

    filtered_sales: List[Dict[str, Any]] = []
    for sale in all_sales:
        sale_items = items_by_sale.get(int(sale["id"]), [])
        if q:
            sale_match = (
                q in str(sale.get("invoiceNo", "")).lower()
                or q in str(sale.get("queueNumber", "")).lower()
                or q in str(sale.get("customerName", "")).lower()
                or q in str(sale.get("operatorName", "")).lower()
                or q in str(sale.get("paymentMethod", "")).lower()
            )
            item_match = any(
                q in str(it.get("productName", "")).lower() or q in str(it.get("barcode", "")).lower()
                for it in sale_items
            )
            if not (sale_match or item_match):
                continue
        sale_copy = dict(sale)
        sale_copy["items"] = sale_items
        filtered_sales.append(sale_copy)

    # Sort descending by numeric queue sequence, then queue label, then timestamp, then id
    filtered_sales.sort(
        key=lambda s: (
            _extract_queue_seq(str(s.get("queueNumber", ""))),
            str(s.get("queueNumber", "")).strip().upper(),
            int(s.get("timestamp", 0)),
            int(s.get("id", 0)),
        ),
        reverse=True,
    )

    # Aggregate items across filtered sales (matching SalesReportAggregator semantics)
    grouped_items: Dict[str, Dict[str, Any]] = {}
    payment_map: Dict[str, Dict[str, Any]] = {}
    daily_map: Dict[str, Dict[str, Any]] = {}
    total_discount = 0
    total_tax = 0
    total_invoice_amount = 0

    for sale in filtered_sales:
        total_discount += int(sale.get("discountAmount", 0))
        total_tax += int(sale.get("taxAmount", 0))
        total_invoice_amount += int(sale.get("total", 0))

        pm = str(sale.get("paymentMethod", "TUNAI") or "TUNAI").upper()
        pm_entry = payment_map.setdefault(pm, {"method": pm, "count": 0, "total": 0})
        pm_entry["count"] += 1
        pm_entry["total"] += int(sale.get("total", 0))

        ts_ms = int(sale.get("timestamp", 0))
        day_label = datetime.fromtimestamp(ts_ms / 1000.0).strftime("%Y-%m-%d") if ts_ms > 0 else "Unknown"
        day_entry = daily_map.setdefault(
            day_label, {"date": day_label, "salesCount": 0, "revenue": 0, "cost": 0, "profit": 0}
        )
        day_entry["salesCount"] += 1

        sale_matches_directly = bool(q) and (
            q in str(sale.get("invoiceNo", "")).lower()
            or q in str(sale.get("queueNumber", "")).lower()
            or q in str(sale.get("customerName", "")).lower()
            or q in str(sale.get("operatorName", "")).lower()
            or q in str(sale.get("paymentMethod", "")).lower()
        )

        for it in sale.get("items", []):
            if q and not sale_matches_directly:
                if q not in str(it.get("productName", "")).lower() and q not in str(it.get("barcode", "")).lower():
                    continue
            pid = int(it.get("productId", 0))
            pname = str(it.get("productName", ""))
            key = f"ID:{pid}" if pid > 0 else f"NAME:{pname.lower()}"
            qty = int(it.get("qty", 0))
            ret = int(it.get("returnedQty", 0))
            net = max(0, qty - ret)
            unit_price = int(it.get("unitPrice", 0))
            cost_price = int(it.get("costPrice", 0))
            line_sell = int(it.get("subtotal", unit_price * qty)) if ret <= 0 else unit_price * net
            line_cost = cost_price * net

            day_entry["revenue"] += line_sell
            day_entry["cost"] += line_cost
            day_entry["profit"] += line_sell - line_cost

            agg = grouped_items.setdefault(
                key,
                {
                    "productId": pid,
                    "productName": pname,
                    "barcode": str(it.get("barcode", "")),
                    "qtySold": 0,
                    "returnedQty": 0,
                    "netQty": 0,
                    "totalSell": 0,
                    "totalCost": 0,
                    "_lastUnitPrice": unit_price,
                    "_lastCostPrice": cost_price,
                },
            )
            agg["qtySold"] += qty
            agg["returnedQty"] += ret
            agg["netQty"] += net
            agg["totalSell"] += line_sell
            agg["totalCost"] += line_cost

    item_summaries: List[Dict[str, Any]] = []
    for agg in grouped_items.values():
        net_qty = agg["netQty"]
        total_sell = agg["totalSell"]
        total_cost = agg["totalCost"]
        total_profit = total_sell - total_cost
        avg_sell = (total_sell // net_qty) if net_qty > 0 else agg["_lastUnitPrice"]
        avg_buy = (total_cost // net_qty) if net_qty > 0 else agg["_lastCostPrice"]
        item_summaries.append(
            {
                "productId": agg["productId"],
                "productName": agg["productName"],
                "barcode": agg["barcode"],
                "qtySold": agg["qtySold"],
                "returnedQty": agg["returnedQty"],
                "netQty": net_qty,
                "totalSell": total_sell,
                "totalCost": total_cost,
                "totalProfit": total_profit,
                "avgSellPrice": avg_sell,
                "avgBuyPrice": avg_buy,
            }
        )

    item_summaries.sort(
        key=lambda row: (-row["netQty"], -row["totalSell"], row["productName"].lower())
    )

    total_revenue = sum(r["totalSell"] for r in item_summaries)
    total_cost = sum(r["totalCost"] for r in item_summaries)
    total_profit = total_revenue - total_cost
    total_net_qty = sum(r["netQty"] for r in item_summaries)
    top_selling = [r for r in item_summaries if r["netQty"] > 0][:5]
    payment_breakdown = sorted(payment_map.values(), key=lambda x: -x["total"])
    daily_series = sorted(daily_map.values(), key=lambda x: x["date"])[-14:]

    return {
        "period": resolved_period,
        "query": search.strip(),
        "generatedAtMs": int(time.time() * 1000),
        "summary": {
            "totalRevenue": total_revenue,
            "totalInvoiceAmount": total_invoice_amount,
            "totalCost": total_cost,
            "totalProfit": total_profit,
            "totalDiscount": total_discount,
            "totalTax": total_tax,
            "totalNetQty": total_net_qty,
            "salesCount": len(filtered_sales),
            "totalExpenses": expense_total,
            "totalPurchases": purchase_total,
            "estimatedNet": total_invoice_amount - expense_total,
            "totalCashBalance": total_cash,
            "totalPiutang": total_piutang,
            "totalHutang": total_hutang,
            "netCashWealth": total_cash + total_piutang - total_hutang,
        },
        "paymentBreakdown": payment_breakdown,
        "topSellingProducts": top_selling,
        "itemSummaries": item_summaries,
        "dailySeries": daily_series,
        "sales": filtered_sales,
        "cashboxes": cashboxes,
        "recentCashflows": recent_cashflows,
    }


def export_sales_report_csv(
    db_path: str,
    period: str = "hari_ini",
    search: str = "",
    start_date: str = "",
    end_date: str = "",
) -> str:
    report = get_sales_and_profit_report(
        db_path=db_path,
        period=period,
        search=search,
        start_date=start_date,
        end_date=end_date,
    )
    buf = io.StringIO()
    writer = csv.writer(buf)
    s = report["summary"]
    writer.writerow(["LAPORAN PENJUALAN KASIRKU POS", f"Periode: {report['period']}"])
    writer.writerow(["Total Penjualan", s["totalRevenue"], "Total Harga Beli", s["totalCost"], "Total Laba", s["totalProfit"]])
    writer.writerow(["Jumlah Nota", s["salesCount"], "Item Terjual", s["totalNetQty"], "Pengeluaran", s["totalExpenses"]])
    writer.writerow([])

    writer.writerow(["RINCIAN PENJUALAN PER ITEM"])
    writer.writerow(["No", "Nama Barang", "Barcode", "Qty Bersih", "Retur", "Harga Beli Rata2", "Harga Jual Rata2", "Total Modal", "Total Jual", "Total Laba"])
    for idx, row in enumerate(report["itemSummaries"], start=1):
        writer.writerow([
            idx,
            row["productName"],
            row["barcode"],
            row["netQty"],
            row["returnedQty"],
            row["avgBuyPrice"],
            row["avgSellPrice"],
            row["totalCost"],
            row["totalSell"],
            row["totalProfit"],
        ])
    writer.writerow([])

    writer.writerow(["RIWAYAT PER NOTA (URUTAN ANTRIAN DESC)"])
    writer.writerow(["No Antrian", "No Nota", "Tanggal", "Pelanggan", "Kasir", "Metode", "Total", "Status"])
    for sale in report["sales"]:
        ts_str = datetime.fromtimestamp(int(sale["timestamp"]) / 1000.0).strftime("%Y-%m-%d %H:%M:%S") if sale.get("timestamp") else "-"
        writer.writerow([
            sale.get("queueNumber", ""),
            sale.get("invoiceNo", ""),
            ts_str,
            sale.get("customerName", ""),
            sale.get("operatorName", ""),
            sale.get("paymentMethod", ""),
            sale.get("total", 0),
            sale.get("status", ""),
        ])
    return buf.getvalue()


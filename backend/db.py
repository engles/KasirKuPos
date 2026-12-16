"""Database access layer and atomic POS operations for KasirKu POS Flask backend."""

from contextlib import contextmanager
from datetime import datetime
import errno
import os
import shutil
import sqlite3
import tempfile
import time
from typing import Any, Dict, List, Optional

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
        # Source and destination are on different filesystems (e.g. /tmp -> /home);
        # copy into a temporary file on the destination filesystem first, then atomic-replace.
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
            queue_no = f"{queue_prefix}{next_q:03d}"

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
            invoice_no = f"INV-{datetime.now().strftime('%Y%m%d%H%M%S')}-{next_q:03d}"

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

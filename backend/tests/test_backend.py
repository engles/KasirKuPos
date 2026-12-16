"""Automated tests for KasirKu POS Flask backend modules."""

import errno
import os
import shutil
import sqlite3
import sys
import tempfile
import unittest
from unittest import mock

BACKEND_DIR = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
if BACKEND_DIR not in sys.path:
    sys.path.insert(0, BACKEND_DIR)

import db as pos_db  # noqa: E402
from security import (  # noqa: E402
    is_bearer_authorized,
    is_read_only_sql,
    is_valid_identifier,
    resolve_confined_path,
    validate_uploaded_sqlite,
)


class BackendSecurityAndDbTests(unittest.TestCase):
    def setUp(self):
        self.tmp_dir = tempfile.mkdtemp(prefix="kasirku_test_")
        self.db_path = os.path.join(self.tmp_dir, "kasirku_pos.db")
        pos_db.ensure_db_initialized(self.db_path)

    def tearDown(self):
        shutil.rmtree(self.tmp_dir, ignore_errors=True)

    def test_bearer_auth_and_identifiers(self):
        self.assertTrue(is_bearer_authorized("Bearer secret-token-123", "secret-token-123"))
        self.assertFalse(is_bearer_authorized("Bearer wrong-token", "secret-token-123"))
        self.assertFalse(is_bearer_authorized("Bearer anything", ""))
        self.assertFalse(is_bearer_authorized("Basic abc", "secret-token-123"))

        self.assertTrue(is_valid_identifier("products"))
        self.assertTrue(is_valid_identifier("sale_items"))
        self.assertFalse(is_valid_identifier("products; DROP TABLE sales"))
        self.assertFalse(is_valid_identifier("123invalid"))

    def test_read_only_sql_filter(self):
        self.assertTrue(is_read_only_sql("SELECT * FROM products LIMIT 10;"))
        self.assertTrue(is_read_only_sql("  -- comment\nPRAGMA table_info(sales)"))
        self.assertTrue(is_read_only_sql("/* header */ WITH c AS (SELECT 1) SELECT * FROM c"))
        self.assertFalse(is_read_only_sql("DROP TABLE products"))
        self.assertFalse(is_read_only_sql("SELECT 1; DELETE FROM sales"))
        self.assertFalse(is_read_only_sql("WITH d AS (SELECT 1) DELETE FROM products"))

    def test_path_confinement(self):
        safe = resolve_confined_path(self.tmp_dir, "./data/kasirku.db")
        self.assertTrue(safe.startswith(os.path.realpath(self.tmp_dir) + os.sep))
        with self.assertRaises(ValueError):
            resolve_confined_path(self.tmp_dir, "../outside.db")

    def test_product_sale_and_debt_flow_atomic(self):
        product = pos_db.save_product(
            self.db_path,
            {
                "barcode": "899000111222",
                "sku": "SKU-001",
                "name": "Kopi Arabika 250g",
                "categoryId": 1,
                "buyPrice": 30000,
                "sellPrice": 45000,
                "stock": 10,
                "minStock": 2,
                "unit": "Pcs",
            },
        )
        self.assertEqual(product["stock"], 10)

        # Tempo sale with partial payment creates PIUTANG and deducts stock
        sale = pos_db.create_sale_transaction(
            self.db_path,
            {
                "paymentMethod": "TEMPO",
                "cashboxId": 1,
                "customerName": "Warung Maju",
                "paidAmount": 40000,
                "operatorName": "Admin",
                "items": [{"productId": product["id"], "qty": 2}],
            },
        )
        self.assertEqual(sale["total"], 90000)
        self.assertEqual(sale["status"], "TEMPO")

        products = pos_db.list_products(self.db_path, search="Arabika")
        self.assertEqual(len(products), 1)
        self.assertEqual(products[0]["stock"], 8)

        summary = pos_db.get_dashboard_summary(self.db_path)
        self.assertEqual(summary["todayRevenue"], 90000)
        self.assertEqual(summary["totalCashBalance"], 40000)
        self.assertEqual(summary["totalPiutang"], 50000)

        # Pay remaining piutang
        with pos_db.open_ro_connection(self.db_path) as conn:
            debt = conn.execute("SELECT * FROM debts_receivables WHERE type = 'PIUTANG'").fetchone()
        self.assertIsNotNone(debt)
        paid = pos_db.pay_debt_or_receivable(self.db_path, debt["id"], 50000, 1, "Admin")
        self.assertEqual(paid["status"], "LUNAS")
        self.assertEqual(pos_db.get_dashboard_summary(self.db_path)["totalPiutang"], 0)

    def test_upload_validation_and_snapshot_download(self):
        tables = pos_db.inspect_tables(self.db_path)
        names = {t["name"] for t in tables}
        self.assertIn("products", names)
        self.assertIn("sales", names)

        snapshot = pos_db.create_consistent_snapshot(self.db_path)
        try:
            ok, msg, _ = validate_uploaded_sqlite(snapshot)
            self.assertTrue(ok, msg)
        finally:
            if os.path.exists(snapshot):
                os.remove(snapshot)

        # Reject non-SQLite file
        bad_file = os.path.join(self.tmp_dir, "bad.db")
        with open(bad_file, "wb") as fp:
            fp.write(b"not a sqlite database" * 10)
        ok, _, _ = validate_uploaded_sqlite(bad_file)
        self.assertFalse(ok)

        # Reject SQLite missing KasirKu tables
        empty_db = os.path.join(self.tmp_dir, "empty.db")
        conn = sqlite3.connect(empty_db)
        conn.execute("CREATE TABLE unrelated (id INTEGER PRIMARY KEY)")
        conn.commit()
        conn.close()
        ok, _, _ = validate_uploaded_sqlite(empty_db)
        self.assertFalse(ok)

    def test_replace_database_atomically_handles_cross_device_exdev(self):
        src_snapshot = pos_db.create_consistent_snapshot(self.db_path)
        target_dir = os.path.join(self.tmp_dir, "nested", "data")
        target_db = os.path.join(target_dir, "kasirku_pos.db")
        real_replace = os.replace

        def exdev_on_first_call(src, dst):
            if src == src_snapshot:
                raise OSError(errno.EXDEV, "Invalid cross-device link")
            return real_replace(src, dst)

        try:
            with mock.patch("db.os.replace", side_effect=exdev_on_first_call):
                tables = pos_db.replace_database_atomically(target_db, src_snapshot)
            self.assertIn("products", tables)
            self.assertTrue(os.path.isfile(target_db))
        finally:
            if os.path.exists(src_snapshot):
                os.remove(src_snapshot)


if __name__ == "__main__":
    unittest.main()

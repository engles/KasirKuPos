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

    def test_store_info_and_sales_profit_report_and_csv(self):
        p1 = pos_db.save_product(
            self.db_path,
            {
                "barcode": "899111",
                "sku": "SKU-A",
                "name": "Teh Tarik Botol",
                "categoryId": 1,
                "buyPrice": 4000,
                "sellPrice": 7000,
                "stock": 6,
                "minStock": 5,
            },
        )
        p2 = pos_db.save_product(
            self.db_path,
            {
                "barcode": "899222",
                "sku": "SKU-B",
                "name": "Roti Cokelat",
                "categoryId": 1,
                "buyPrice": 5000,
                "sellPrice": 8000,
                "stock": 20,
                "minStock": 5,
            },
        )
        pos_db.create_sale_transaction(
            self.db_path,
            {
                "paymentMethod": "TUNAI",
                "cashboxId": 1,
                "customerName": "Andi",
                "paidAmount": 15000,
                "operatorName": "Owner",
                "items": [{"productId": p1["id"], "qty": 1}, {"productId": p2["id"], "qty": 1}],
            },
        )
        pos_db.create_sale_transaction(
            self.db_path,
            {
                "paymentMethod": "QRIS",
                "cashboxId": 3,
                "customerName": "Siti",
                "paidAmount": 21000,
                "operatorName": "Kasir",
                "items": [{"productId": p1["id"], "qty": 3}],
            },
        )

        info = pos_db.get_store_and_system_info(self.db_path)
        self.assertIn("store", info)
        self.assertEqual(info["counts"]["activeProducts"], 2)
        self.assertTrue(any(p["name"] == "Teh Tarik Botol" for p in info["lowStockProducts"]))
        for op in info["operators"]:
            self.assertNotIn("pin", op)

        report = pos_db.get_sales_and_profit_report(self.db_path, period="hari_ini")
        self.assertEqual(report["summary"]["salesCount"], 2)
        self.assertEqual(report["summary"]["totalRevenue"], 36000)
        self.assertEqual(report["summary"]["totalCost"], 21000)
        self.assertEqual(report["summary"]["totalProfit"], 15000)
        self.assertEqual(report["topSellingProducts"][0]["productName"], "Teh Tarik Botol")
        self.assertEqual(report["sales"][0]["queueNumber"], "A-002")
        self.assertEqual(report["sales"][1]["queueNumber"], "A-001")

        csv_text = pos_db.export_sales_report_csv(self.db_path, period="hari_ini")
        self.assertIn("Teh Tarik Botol", csv_text)
        self.assertIn("A-002", csv_text)

    def test_separated_html_templates_isolate_summary(self):
        templates_dir = os.path.join(BACKEND_DIR, "templates")

        def read_tpl(name: str) -> str:
            with open(os.path.join(templates_dir, name), "r", encoding="utf-8") as fp:
                return fp.read()

        panel_base = read_tpl("_panel_base.html")
        self.assertIn('id="panelSidebar"', panel_base)
        self.assertNotIn('id="statRevenue"', panel_base)
        self.assertNotIn('id="kpiRevenue"', panel_base)

        summary_tpl = read_tpl("summary.html")
        self.assertIn('id="statRevenue"', summary_tpl)
        self.assertIn('{% extends "_panel_base.html" %}', summary_tpl)

        for non_summary_tpl in (
            "index.html",
            "products.html",
            "sales.html",
            "debts.html",
            "cashbox.html",
            "sqlite.html",
            "settings.html",
        ):
            content = read_tpl(non_summary_tpl)
            self.assertIn('{% extends "_panel_base.html" %}', content)
            self.assertNotIn('id="statRevenue"', content)

        reports_base = read_tpl("_reports_base.html")
        self.assertIn('id="reportSidebar"', reports_base)
        self.assertNotIn('id="sec-kpi"', reports_base)
        self.assertNotIn('id="kpiRevenue"', reports_base)

        rep_summary = read_tpl("reports_summary.html")
        self.assertIn('id="sec-kpi"', rep_summary)
        self.assertIn('id="kpiRevenue"', rep_summary)

        for non_kpi_report in (
            "reports_info.html",
            "reports_sales.html",
            "reports_invoices.html",
        ):
            content = read_tpl(non_kpi_report)
            self.assertIn('{% extends "_reports_base.html" %}', content)
            self.assertNotIn('id="sec-kpi"', content)
            self.assertNotIn('id="kpiRevenue"', content)

        self.assertFalse(os.path.exists(os.path.join(templates_dir, "reports_panel.html")))

    def test_receipt_preview_and_print_templates_have_tagline_city_and_no_queue(self):
        templates_dir = os.path.join(BACKEND_DIR, "templates")

        def read_tpl(name: str) -> str:
            with open(os.path.join(templates_dir, name), "r", encoding="utf-8") as fp:
                return fp.read()

        panel_base = read_tpl("_panel_base.html")
        self.assertIn('id="printStoreTagline"', panel_base)
        self.assertIn("panelState.storeTagline", panel_base)
        self.assertIn("[panelState.storeAddress, panelState.storeCity]", panel_base)
        self.assertNotIn("<span>Antrean</span>", panel_base)

        rep_invoices = read_tpl("reports_invoices.html")
        self.assertIn("storeTagline", rep_invoices)
        self.assertIn("[store.address, store.city]", rep_invoices)
        self.assertNotIn("Antrian: ${escHtml(sale.queueNumber", rep_invoices)

        pos_web = read_tpl("kasirku_pos_web.html")
        self.assertIn('id="rec-store-tagline"', pos_web)
        self.assertIn("[st.address, st.city].filter(Boolean).join(', ')", pos_web)
        self.assertNotIn('id="rec-queue-no"', pos_web)

    def test_flask_web_panel_and_report_routes(self):
        try:
            from app import create_app  # noqa: E402
        except ImportError:
            self.skipTest("Flask not installed in current python interpreter")
            return

        with mock.patch.dict(
            os.environ,
            {"KASIRKU_DB_PATH": self.db_path, "KASIRKU_API_TOKEN": "test-panel-token"},
        ):
            flask_app = create_app()
            client = flask_app.test_client()

            pos_resp = client.get("/")
            self.assertEqual(pos_resp.status_code, 200)
            self.assertIn(b"Keranjang Kasir", pos_resp.data)
            self.assertNotIn(b'id="statRevenue"', pos_resp.data)

            sum_resp = client.get("/ringkasan")
            self.assertEqual(sum_resp.status_code, 200)
            self.assertIn(b'id="statRevenue"', sum_resp.data)

            for route in ("/produk", "/penjualan", "/hutang", "/kas", "/sqlite", "/pengaturan"):
                resp = client.get(route)
                self.assertEqual(resp.status_code, 200, route)
                self.assertNotIn(b'id="statRevenue"', resp.data, route)

            html_resp = client.get("/laporan")
            self.assertEqual(html_resp.status_code, 200)
            self.assertIn(b"Web Panel Informasi Toko", html_resp.data)
            self.assertIn(b'id="sec-kpi"', html_resp.data)

            panel_resp = client.get("/panel")
            self.assertEqual(panel_resp.status_code, 200)

            for rep_route in ("/laporan/informasi", "/laporan/penjualan", "/laporan/nota"):
                resp = client.get(rep_route)
                self.assertEqual(resp.status_code, 200, rep_route)
                self.assertNotIn(b'id="sec-kpi"', resp.data, rep_route)

            unauth = client.get("/api/reports/info")
            self.assertEqual(unauth.status_code, 401)

            headers = {"Authorization": "Bearer test-panel-token"}
            info_resp = client.get("/api/reports/info", headers=headers)
            self.assertEqual(info_resp.status_code, 200)
            self.assertTrue(info_resp.get_json()["ok"])

            rep_resp = client.get("/api/reports/summary?period=hari_ini", headers=headers)
            self.assertEqual(rep_resp.status_code, 200)
            self.assertTrue(rep_resp.get_json()["ok"])

            csv_resp = client.get("/api/reports/export.csv?period=hari_ini", headers=headers)
            self.assertEqual(csv_resp.status_code, 200)
            self.assertIn("text/csv", csv_resp.content_type)


if __name__ == "__main__":
    unittest.main()

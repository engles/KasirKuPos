"""Flask backend server for KasirKu POS (SQLite sync, explorer, and POS REST API)."""

import hmac
import logging
import os
import tempfile
from typing import Optional

from dotenv import load_dotenv
from flask import Flask, Response, after_this_request, jsonify, render_template, request, send_file, session

import db as pos_db
from security import is_bearer_authorized, resolve_confined_path

load_dotenv()
load_dotenv(os.path.join('/home/kasirkupos/backend/','.env'))


BASE_DIR = os.path.dirname(os.path.abspath(__file__))
DEFAULT_DB_PATH = os.path.join(BASE_DIR, "data", "kasirku_pos.db")

logger = logging.getLogger("kasirku_backend")


def parse_int_arg(raw_value: Optional[str], default: int, min_val: int, max_val: int) -> int:
    try:
        parsed = int(raw_value) if raw_value is not None else default
    except (TypeError, ValueError):
        parsed = default
    return max(min_val, min(max_val, parsed))


def resolve_database_path() -> str:
    raw = (os.environ.get("KASIRKU_DB_PATH") or "").strip()
    if not raw:
        return os.path.realpath(DEFAULT_DB_PATH)
    if os.path.isabs(raw):
        normalized = os.path.realpath(raw)
        if ".." in raw.split("/") or ".." in raw.split("\\"):
            raise ValueError("KASIRKU_DB_PATH tidak boleh mengandung segmen '..'")
        return normalized
    return resolve_confined_path(BASE_DIR, raw)


def create_app() -> Flask:
    app = Flask(__name__, template_folder="templates")
    app.secret_key = (
        os.environ.get("FLASK_SECRET_KEY")
        or os.environ.get("KASIRKU_API_TOKEN")
        or "kasirku-pythonanywhere-secret-key"
    )
    app.config["MAX_CONTENT_LENGTH"] = 50 * 1024 * 1024  # 50 MB max SQLite upload

    @app.after_request
    def apply_security_headers(response):
        response.headers["X-Content-Type-Options"] = "nosniff"
        if request.path.startswith("/api/"):
            response.headers["Cache-Control"] = "no-store"
        return response

    @app.before_request
    def verify_api_auth():
        if not request.path.startswith("/api/") or request.path == "/api/auth/login":
            return None
        expected_token = (os.environ.get("KASIRKU_API_TOKEN") or "").strip()
        if not expected_token:
            return (
                jsonify(
                    {
                        "ok": False,
                        "error": "KASIRKU_API_TOKEN belum dikonfigurasi pada server",
                    }
                ),
                503,
            )
        auth_header = request.headers.get("Authorization", "")
        if is_bearer_authorized(auth_header, expected_token):
            return None
        if session.get("kasirku_authenticated") is True:
            return None
        return jsonify({"ok": False, "error": "Unauthorized"}), 401

    def db_path() -> str:
        return resolve_database_path()

    @app.get("/")
    @app.get("/pos")
    def index():
        return render_template("index.html")

    @app.get("/ringkasan")
    @app.get("/summary")
    def panel_summary():
        return render_template("summary.html")

    @app.get("/produk")
    def panel_products():
        return render_template("products.html")

    @app.get("/penjualan")
    def panel_sales():
        return render_template("sales.html")

    @app.get("/hutang")
    def panel_debts():
        return render_template("debts.html")

    @app.get("/kas")
    def panel_cashbox():
        return render_template("cashbox.html")

    @app.get("/sqlite")
    def panel_sqlite():
        return render_template("sqlite.html")

    @app.get("/pengaturan")
    def panel_settings():
        return render_template("settings.html")

    @app.get("/web")
    def indexweb():
        return render_template("kasirku_pos_web.html")

    @app.get("/laporan")
    @app.get("/panel")
    @app.get("/laporan/ringkasan")
    def reports_panel():
        return render_template("reports_summary.html")

    @app.get("/laporan/informasi")
    @app.get("/informasi")
    def reports_info_page():
        return render_template("reports_info.html")

    @app.get("/laporan/penjualan")
    def reports_sales_page():
        return render_template("reports_sales.html")

    @app.get("/laporan/nota")
    def reports_invoices_page():
        return render_template("reports_invoices.html")

    @app.get("/kasir-web")
    def kasir_web():
        return render_template("kasirku_pos_web.html")

    @app.post("/api/auth/login")
    def web_login():
        expected_token = (os.environ.get("KASIRKU_API_TOKEN") or "").strip()
        if not expected_token:
            return jsonify({"ok": False, "error": "KASIRKU_API_TOKEN belum dikonfigurasi pada server"}), 503
        payload = request.get_json(silent=True) or {}
        provided = str(payload.get("token", "")).strip()
        if provided and hmac.compare_digest(provided.encode("utf-8"), expected_token.encode("utf-8")):
            session["kasirku_authenticated"] = True
            return jsonify({"ok": True})
        return jsonify({"ok": False, "error": "Token tidak valid"}), 401

    @app.post("/api/auth/logout")
    def web_logout():
        session.clear()
        return jsonify({"ok": True})

    @app.get("/health")
    def healthcheck():
        path = db_path()
        pos_db.ensure_db_initialized(path)
        return jsonify({"ok": True, "service": "kasirku-pos-flask", "db_ready": os.path.isfile(path)})

    # ------------------------------------------------------------------
    # Android App SQLite Sync & Explorer Endpoints (WEB_APP Mode)
    # ------------------------------------------------------------------

    @app.get("/api/sqlite/tables")
    def sqlite_list_tables():
        tables = pos_db.inspect_tables(db_path())
        return jsonify({"ok": True, "tables": tables})

    @app.post("/api/sqlite/query")
    def sqlite_run_query():
        data = request.get_json(silent=True) or {}
        sql = data.get("sql")
        if not isinstance(sql, str) or not sql.strip():
            return jsonify({"ok": False, "error": "Parameter 'sql' wajib diisi"}), 400
        try:
            max_rows = int(data.get("limit", 200))
        except (TypeError, ValueError):
            max_rows = 200
        try:
            result = pos_db.run_read_only_query(db_path(), sql, max_rows=max_rows)
            return jsonify({"ok": True, **result})
        except ValueError as err:
            return jsonify({"ok": False, "error": str(err)}), 400
        except Exception:
            logger.exception("SQLite query failed")
            return jsonify({"ok": False, "error": "Query SQLite gagal dijalankan"}), 400

    @app.get("/api/sqlite/download")
    def sqlite_download_db():
        snapshot_path = pos_db.create_consistent_snapshot(db_path())

        @after_this_request
        def cleanup(response):
            try:
                if os.path.exists(snapshot_path):
                    os.remove(snapshot_path)
            except OSError:
                pass
            return response

        return send_file(
            snapshot_path,
            mimetype="application/octet-stream",
            as_attachment=True,
            download_name="kasirku_pos.db",
        )

    @app.post("/api/sqlite/upload")
    def sqlite_upload_db():
        uploaded = request.files.get("file") or request.files.get("content")
        if uploaded is None:
            return jsonify({"ok": False, "error": "File SQLite tidak ditemukan pada request"}), 400

        target_path = db_path()
        target_dir = os.path.dirname(target_path) or BASE_DIR
        os.makedirs(target_dir, exist_ok=True)
        fd, tmp_path = tempfile.mkstemp(prefix=".kasirku_up_", suffix=".db", dir=target_dir)
        os.close(fd)
        try:
            uploaded.save(tmp_path)
            tables = pos_db.replace_database_atomically(target_path, tmp_path)
            return jsonify({"ok": True, "tables": tables})
        except ValueError as err:
            return jsonify({"ok": False, "error": str(err)}), 400
        except Exception:
            logger.exception("SQLite upload failed")
            return jsonify({"ok": False, "error": "Gagal memproses upload database SQLite"}), 500
        finally:
            if os.path.exists(tmp_path):
                try:
                    os.remove(tmp_path)
                except OSError:
                    pass

    # ------------------------------------------------------------------
    # POS REST API Endpoints
    # ------------------------------------------------------------------

    @app.get("/api/dashboard/summary")
    def dashboard_summary():
        return jsonify({"ok": True, "summary": pos_db.get_dashboard_summary(db_path())})

    @app.get("/api/reports/info")
    def reports_info():
        return jsonify({"ok": True, "info": pos_db.get_store_and_system_info(db_path())})

    @app.get("/api/reports/summary")
    def reports_summary():
        period = request.args.get("period", "hari_ini")
        search = request.args.get("q", "")
        start_date = request.args.get("startDate", "")
        end_date = request.args.get("endDate", "")
        report = pos_db.get_sales_and_profit_report(
            db_path(),
            period=period,
            search=search,
            start_date=start_date,
            end_date=end_date,
        )
        return jsonify({"ok": True, "report": report})

    @app.get("/api/reports/export.csv")
    def reports_export_csv():
        period = request.args.get("period", "hari_ini")
        search = request.args.get("q", "")
        start_date = request.args.get("startDate", "")
        end_date = request.args.get("endDate", "")
        csv_text = pos_db.export_sales_report_csv(
            db_path(),
            period=period,
            search=search,
            start_date=start_date,
            end_date=end_date,
        )
        safe_period = "".join(ch for ch in (period or "hari_ini").lower() if ch.isalnum() or ch in "_-") or "laporan"
        return Response(
            csv_text,
            mimetype="text/csv; charset=utf-8",
            headers={
                "Content-Disposition": f'attachment; filename="laporan_kasirku_{safe_period}.csv"',
            },
        )

    @app.get("/api/products")
    def get_products():
        search = request.args.get("q", "")
        raw_cat = request.args.get("categoryId")
        category_id: Optional[int] = int(raw_cat) if raw_cat and raw_cat.isdigit() else None
        products = pos_db.list_products(db_path(), search=search, category_id=category_id)
        return jsonify({"ok": True, "products": products})

    @app.post("/api/products")
    def create_product():
        payload = request.get_json(silent=True) or {}
        try:
            saved = pos_db.save_product(db_path(), payload)
            return jsonify({"ok": True, "product": saved}), 201
        except (ValueError, TypeError) as err:
            return jsonify({"ok": False, "error": str(err)}), 400

    @app.put("/api/products/<int:product_id>")
    def update_product(product_id: int):
        payload = request.get_json(silent=True) or {}
        try:
            saved = pos_db.save_product(db_path(), payload, product_id=product_id)
            return jsonify({"ok": True, "product": saved})
        except LookupError as err:
            return jsonify({"ok": False, "error": str(err)}), 404
        except (ValueError, TypeError) as err:
            return jsonify({"ok": False, "error": str(err)}), 400

    @app.delete("/api/products/<int:product_id>")
    def remove_product(product_id: int):
        try:
            pos_db.delete_product(db_path(), product_id)
            return jsonify({"ok": True})
        except LookupError as err:
            return jsonify({"ok": False, "error": str(err)}), 404

    @app.get("/api/categories")
    def get_categories():
        path = db_path()
        pos_db.ensure_db_initialized(path)
        with pos_db.open_ro_connection(path) as conn:
            rows = [pos_db.row_to_dict(r) for r in conn.execute("SELECT * FROM categories ORDER BY name ASC").fetchall()]
        return jsonify({"ok": True, "categories": rows})

    @app.post("/api/categories")
    def create_category():
        payload = request.get_json(silent=True) or {}
        name = str(payload.get("name", "")).strip()
        color_hex = str(payload.get("colorHex", "#0B6E4F")).strip() or "#0B6E4F"
        if not name:
            return jsonify({"ok": False, "error": "Nama kategori wajib diisi"}), 400
        path = db_path()
        pos_db.ensure_db_initialized(path)
        with pos_db.open_rw_connection(path) as conn:
            cur = conn.execute("INSERT INTO categories (name, colorHex) VALUES (?, ?)", (name, color_hex))
            row = conn.execute("SELECT * FROM categories WHERE id = ?", (cur.lastrowid,)).fetchone()
        return jsonify({"ok": True, "category": pos_db.row_to_dict(row)}), 201

    @app.get("/api/customers")
    def get_customers():
        path = db_path()
        pos_db.ensure_db_initialized(path)
        with pos_db.open_ro_connection(path) as conn:
            rows = [pos_db.row_to_dict(r) for r in conn.execute("SELECT * FROM customers ORDER BY name ASC").fetchall()]
        return jsonify({"ok": True, "customers": rows})

    @app.post("/api/customers")
    def create_customer():
        payload = request.get_json(silent=True) or {}
        name = str(payload.get("name", "")).strip()
        if not name:
            return jsonify({"ok": False, "error": "Nama customer wajib diisi"}), 400
        try:
            price_level_id = int(payload.get("priceLevelId", 1))
        except (TypeError, ValueError):
            return jsonify({"ok": False, "error": "priceLevelId harus berupa angka"}), 400
        path = db_path()
        pos_db.ensure_db_initialized(path)
        with pos_db.open_rw_connection(path) as conn:
            cur = conn.execute(
                "INSERT INTO customers (name, phone, address, priceLevelId, notes) VALUES (?, ?, ?, ?, ?)",
                (
                    name,
                    str(payload.get("phone", "")).strip(),
                    str(payload.get("address", "")).strip(),
                    price_level_id,
                    str(payload.get("notes", "")).strip(),
                ),
            )
            row = conn.execute("SELECT * FROM customers WHERE id = ?", (cur.lastrowid,)).fetchone()
        return jsonify({"ok": True, "customer": pos_db.row_to_dict(row)}), 201

    @app.get("/api/suppliers")
    def get_suppliers():
        path = db_path()
        pos_db.ensure_db_initialized(path)
        with pos_db.open_ro_connection(path) as conn:
            rows = [pos_db.row_to_dict(r) for r in conn.execute("SELECT * FROM suppliers ORDER BY name ASC").fetchall()]
        return jsonify({"ok": True, "suppliers": rows})

    @app.get("/api/sales")
    def get_sales():
        path = db_path()
        pos_db.ensure_db_initialized(path)
        limit = parse_int_arg(request.args.get("limit"), default=50, min_val=1, max_val=200)
        with pos_db.open_ro_connection(path) as conn:
            rows = [
                pos_db.row_to_dict(r)
                for r in conn.execute("SELECT * FROM sales ORDER BY timestamp DESC LIMIT ?", (limit,)).fetchall()
            ]
        return jsonify({"ok": True, "sales": rows})

    @app.get("/api/sales/<int:sale_id>")
    def get_sale_detail(sale_id: int):
        path = db_path()
        pos_db.ensure_db_initialized(path)
        with pos_db.open_ro_connection(path) as conn:
            sale = conn.execute("SELECT * FROM sales WHERE id = ?", (sale_id,)).fetchone()
            if sale is None:
                return jsonify({"ok": False, "error": "Transaksi penjualan tidak ditemukan"}), 404
            items = conn.execute("SELECT * FROM sale_items WHERE saleId = ? ORDER BY id ASC", (sale_id,)).fetchall()
        data = pos_db.row_to_dict(sale)
        data["items"] = [pos_db.row_to_dict(i) for i in items]
        return jsonify({"ok": True, "sale": data})

    @app.post("/api/sales")
    def create_sale():
        payload = request.get_json(silent=True) or {}
        try:
            sale = pos_db.create_sale_transaction(db_path(), payload)
            return jsonify({"ok": True, "sale": sale}), 201
        except LookupError as err:
            return jsonify({"ok": False, "error": str(err)}), 404
        except (ValueError, TypeError) as err:
            return jsonify({"ok": False, "error": str(err)}), 400

    @app.get("/api/cashboxes")
    def get_cashboxes():
        path = db_path()
        pos_db.ensure_db_initialized(path)
        with pos_db.open_ro_connection(path) as conn:
            rows = [pos_db.row_to_dict(r) for r in conn.execute("SELECT * FROM cashboxes ORDER BY id ASC").fetchall()]
        return jsonify({"ok": True, "cashboxes": rows})

    @app.get("/api/cashflows")
    def get_cashflows():
        path = db_path()
        pos_db.ensure_db_initialized(path)
        limit = parse_int_arg(request.args.get("limit"), default=100, min_val=1, max_val=200)
        with pos_db.open_ro_connection(path) as conn:
            rows = [
                pos_db.row_to_dict(r)
                for r in conn.execute("SELECT * FROM cash_flows ORDER BY timestamp DESC LIMIT ?", (limit,)).fetchall()
            ]
        return jsonify({"ok": True, "cashflows": rows})

    @app.get("/api/debts")
    def get_debts():
        path = db_path()
        pos_db.ensure_db_initialized(path)
        debt_type = (request.args.get("type") or "").strip().upper()
        with pos_db.open_ro_connection(path) as conn:
            if debt_type in {"HUTANG", "PIUTANG"}:
                rows = [
                    pos_db.row_to_dict(r)
                    for r in conn.execute(
                        "SELECT * FROM debts_receivables WHERE type = ? ORDER BY timestamp DESC", (debt_type,)
                    ).fetchall()
                ]
            else:
                rows = [
                    pos_db.row_to_dict(r)
                    for r in conn.execute("SELECT * FROM debts_receivables ORDER BY timestamp DESC").fetchall()
                ]
        return jsonify({"ok": True, "records": rows})

    @app.post("/api/debts/<int:record_id>/pay")
    def pay_debt(record_id: int):
        payload = request.get_json(silent=True) or {}
        try:
            amount = int(payload.get("amount", 0))
            cashbox_id = int(payload.get("cashboxId", 1))
            operator_name = str(payload.get("operatorName", "Admin")).strip()
            updated = pos_db.pay_debt_or_receivable(db_path(), record_id, amount, cashbox_id, operator_name)
            return jsonify({"ok": True, "record": updated})
        except LookupError as err:
            return jsonify({"ok": False, "error": str(err)}), 404
        except (ValueError, TypeError) as err:
            return jsonify({"ok": False, "error": str(err)}), 400

    @app.get("/api/settings")
    def get_settings():
        path = db_path()
        pos_db.ensure_db_initialized(path)
        with pos_db.open_ro_connection(path) as conn:
            row = conn.execute("SELECT * FROM store_settings WHERE id = 1").fetchone()
        return jsonify({"ok": True, "settings": pos_db.row_to_dict(row) if row else {}})

    @app.put("/api/settings")
    def update_settings():
        payload = request.get_json(silent=True) or {}
        allowed = {
            "storeName",
            "tagline",
            "phone",
            "email",
            "address",
            "city",
            "postalCode",
            "taxPercent",
            "queuePrefix",
            "autoResetQueueDaily",
            "paperWidthMm",
            "receiptFooter",
        }
        updates = {}
        for k, v in payload.items():
            if k in allowed and isinstance(v, (str, int, float, bool)):
                if k == "paperWidthMm":
                    pw = int(v)
                    if pw not in {58, 80, 210}:
                        return jsonify({"ok": False, "error": "Ukuran kertas struk harus 58, 80, atau 210 mm"}), 400
                    updates[k] = pw
                else:
                    updates[k] = int(v) if isinstance(v, bool) else v
        if not updates:
            return jsonify({"ok": False, "error": "Tidak ada field pengaturan yang diperbarui"}), 400

        set_clause = ", ".join(f'"{k}" = ?' for k in updates.keys())
        values = list(updates.values())
        path = db_path()
        pos_db.ensure_db_initialized(path)
        with pos_db.open_rw_connection(path) as conn:
            conn.execute(f"UPDATE store_settings SET {set_clause} WHERE id = 1", values)
            row = conn.execute("SELECT * FROM store_settings WHERE id = 1").fetchone()
        return jsonify({"ok": True, "settings": pos_db.row_to_dict(row)})

    return app


app = create_app()

from flask_cors import CORS

CORS(app, resources={r"/api/*": {"origins": "*"}, r"/health": {"origins": "*"}})

if __name__ == "__main__":
    port = int(os.environ.get("PORT", "5000"))
    debug = os.environ.get("FLASK_DEBUG", "0") == "1"
    app.run(host="0.0.0.0", port=port, debug=debug)

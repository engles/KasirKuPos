# KasirKu POS — Backend Flask

Backend REST API & sinkronisasi SQLite berbasis **Flask** untuk aplikasi Android **KasirKu POS** (`com.kasirkupos`).

## Struktur Folder
- `app.py` — Aplikasi Flask dengan endpoint sinkronisasi SQLite (`/api/sqlite/*`) dan REST API POS (`/api/*`).
- `db.py` — Lapisan akses database SQLite, transaksi atomik checkout & pelunasan hutang/piutang, serta WAL checkpoint.
- `schema.py` — Skema 18 tabel SQLite yang kompatibel 100% dengan Room Database (`kasirku_pos.db`) di aplikasi Android.
- `security.py` — Validasi Bearer token (`hmac.compare_digest`), filter query SQL baca-saja, validasi integritas SQLite, dan pembatasan path.
- `wsgi.py` — Entry point WSGI siap pakai untuk Gunicorn maupun PythonAnywhere.
- `tests/test_backend.py` — Pengujian otomatis unit & transaksi database.

## Menjalankan Secara Lokal
```bash
cd backend
python3 -m venv .venv
source .venv/bin/activate
pip install -r requirements.txt
cp .env.example .env
# Isi KASIRKU_API_TOKEN pada file .env
python app.py
```

## Deploy ke PythonAnywhere (Web App Mode)
1. Unggah seluruh isi folder `backend/` ke `/home/<username>/kasirku_backend/`.
2. Buat virtualenv & pasang dependensi:
   `pip install -r /home/<username>/kasirku_backend/requirements.txt`
3. Pada file WSGI PythonAnywhere, arahkan ke `/home/<username>/kasirku_backend/wsgi.py` dan atur environment variable:
   - `KASIRKU_DB_PATH=/home/<username>/kasirku_pos.db`
   - `KASIRKU_API_TOKEN=<token_rahasia_anda>`
4. Reload Web App di dashboard PythonAnywhere, lalu di aplikasi Android buka menu **Database PythonAnywhere → Web App API (Flask)**, masukkan URL `https://<username>.pythonanywhere.com` dan API Token yang sama.

# Arahkan ke folder proyek tempat file .env berada
`project_folder = os.path.expanduser('~/nama-proyek')  # Sesuaikan nama foldernya
load_dotenv(os.path.join(project_folder, '.env'))`

## Daftar Endpoint Utama
- `GET /health` — Cek status server & database (publik).
- `GET /api/sqlite/tables` — Daftar tabel & jumlah baris pada `kasirku_pos.db`.
- `POST /api/sqlite/query` — Menjalankan query baca (`SELECT`, `WITH`, `PRAGMA`, `EXPLAIN`).
- `GET /api/sqlite/download` — Mengunduh snapshot konsisten `kasirku_pos.db`.
- `POST /api/sqlite/upload` — Mengunggah & memvalidasi file `kasirku_pos.db` secara atomik.
- `GET /api/dashboard/summary` — Ringkasan omset hari ini, kas, piutang, hutang, dan stok menipis.
- `GET|POST /api/products`, `PUT|DELETE /api/products/<id>` — Manajemen produk.
- `GET|POST /api/categories`, `GET|POST /api/customers`, `GET /api/suppliers`.
- `GET /api/sales`, `GET /api/sales/<id>`, `POST /api/sales` — Transaksi penjualan atomik (potong stok, tambah kas, catat piutang tempo).
- `GET /api/cashboxes`, `GET /api/cashflows`, `GET /api/debts`, `POST /api/debts/<id>/pay`.
- `GET|PUT /api/settings` — Pengaturan toko.

# KasirKu POS

**KasirKu POS** adalah aplikasi **Point of Sale (POS)**, manajemen stok, pembukuan keuangan, dan pelaporan usaha berbasis **Android (Kotlin & Jetpack Compose)** dengan penyimpanan lokal **SQLite (Room Database)**, dukungan multi-kasir melalui **Jaringan Lokal (LAN)**, serta sinkronisasi database cloud **PythonAnywhere**.

---

## Ringkasan Fitur Utama

### 1. Autentikasi, Auto Login & Manajemen Peran (RBAC)
- **Halaman Login Operator**: Selalu tampil di awal saat aplikasi dijalankan agar kasir/admin/owner masuk menggunakan akun masing-masing, dilengkapi chip pilihan cepat operator aktif.
- **Checklist Auto Login**: Opsi **Auto Login** di halaman login untuk masuk otomatis ke sesi terakhir saat aplikasi dibuka kembali.
- **3 Peran Bawaan**: `OWNER`, `ADMIN`, dan `KASIR` dengan pembatasan hak akses:
  - **Konfigurasi Menu per Role**: Owner dapat mengatur menu apa saja yang tampil untuk masing-masing role (`KASIR`, `ADMIN`, `OWNER`).
  - **Mode Baca-Saja untuk Kasir**: Pada menu **Data Produk**, role `KASIR` hanya dapat melihat data produk tanpa tombol ubah/hapus.
  - **Privasi Harga Modal & Laba**: Laporan menampilkan harga beli, harga jual, dan laba untuk `OWNER`/`ADMIN`, sedangkan untuk `KASIR` hanya menampilkan harga jual.
- **Akun Default Awal**:
  - `admin` — PIN `1234` (`OWNER`)
  - `kasir` — PIN `0000` (`KASIR`)

---

### 2. Transaksi Penjualan (POS) & Retur
- **Antarmuka Kasir Fleksibel**:
  - Mendukung tampilan produk **Grid Kartu**, **Daftar Baris**, serta **Mode Padat (Compact)**.
  - Pencarian cepat berdasarkan **nama produk, SKU, atau barcode**, tombol **keranjang belanja**, serta **tambah produk**.
  - **Pemindai Barcode Kamera**: Menggunakan **CameraX + ML Kit Barcode Scanning** untuk scan barcode produk secara langsung.
  - **Kosongkan Keranjang**: Tombol bersihkan keranjang beserta review item sebelum bayar.
- **Harga Bertingkat & Diskon**:
  - Mendukung **Level Harga** (misalnya *Umum / Ecer*, *Member*, *Reseller*, *Grosir*) dan harga khusus per produk.
  - Mendukung **Paket Diskon** (persen atau nominal tetap dengan syarat minimal qty/total belanja), diskon manual, dan pajak toko.
- **Nomor Antrian & Pembayaran Lengkap**:
  - Nomor antrian harian otomatis (dengan opsi reset harian dan pencegahan nomor ganda saat multi-perangkat).
  - Metode pembayaran **Tunai**, **QRIS**, **Transfer**, dan **Tempo (Piutang)** yang otomatis terhubung ke Cashbox sesuai metode bayar.
- **Nota Digital & Cetak Struk**:
  - **Printer Thermal Bluetooth ESC/POS**: Mendukung kertas **58 mm** dan **80 mm**, pencetakan logo struk, auto-print setelah checkout, serta uji cetak.
  - **Bagikan Nota Berbentuk Gambar**: Ekspor tampilan struk menjadi gambar siap kirim melalui WhatsApp atau aplikasi berbagi lainnya.
  - **Bagikan PDF & Teks**: Simpan atau kirim nota dalam format dokumen PDF maupun teks ringkas.
- **Pembelian & Retur**:
  - Pencatatan **Retur Penjualan**, **Pembelian (Kulakan/Stok Masuk)** dari supplier, dan **Retur Pembelian** dengan penyesuaian stok serta saldo kas otomatis.

---

### 3. Produk, Stok & Kontak
- **Kategori Produk**: Pengelompokan produk beserta tag warna.
- **Data Produk**: Kelola nama, barcode, SKU, kategori, satuan, harga beli, harga jual, stok, dan batas stok minimum (*low stock alert*).
- **Data Stok**: Riwayat pergerakan stok (`IN`, `OUT`, `ADJUST`, `SALE`, `PURCHASE`, `RETURN`) dan penyesuaian stok manual.
- **Paket Diskon & Level Harga**: Pengaturan promo paket dan skema harga khusus pelanggan.
- **Data Customer & Supplier**: Buku kontak pelanggan (terhubung ke level harga default & piutang) serta pemasok barang.
- **Manajemen Operator**: Tambah, ubah, aktif/nonaktifkan akun kasir, admin, dan owner beserta PIN masing-masing.

---

### 4. Keuangan & Arus Kas
- **Cashbox Multi-Akun**: Kelola saldo **Tunai (Laci Kasir)**, **Rekening Bank**, dan **E-Wallet / QRIS**.
- **Arus Uang**: Pencatatan otomatis setiap transaksi penjualan/pembelian serta mutasi manual.
- **Mutasi Kas**: Menu khusus **Pengeluaran Umum**, **Pengeluaran Pengiriman**, **Pemasukan Lain-lain**, **Penambahan Saldo**, **Pengurangan Saldo**, dan **Pemindahan Saldo** antar-Cashbox.
- **Hutang & Piutang**: Pantau transaksi tempo supplier/pelanggan, riwayat cicilan, tanggal jatuh tempo, dan pelunasan terintegrasi dengan Cashbox.

---

### 5. Laporan Usaha & Ekspor
- **Laporan Harian**: Ringkasan omzet hari ini, total pengeluaran, jumlah nota, estimasi laba bersih, total hutang/piutang, serta riwayat per nota terurut berdasarkan **nomor antrian terbaru (descending)**.
- **Laporan Penjualan**:
  - Filter periode (**Hari Ini**, **Bulan Ini**, **Tahun Ini**, **Semua**) dan pencarian nota/produk/pelanggan/kasir.
  - **Rincian Barang per Item**: Menampilkan jumlah terjual bersih, total jual, harga beli, harga jual, dan laba (atau harga jual saja untuk Kasir).
  - **Informasi Barang Terlaris**: Menampilkan produk dengan penjualan terbanyak.
  - Daftar per nota terurut nomor antrian **descending** dan dapat diklik untuk membuka/mencetak ulang nota.
- **Laporan Bulanan & Laporan Tahunan**: Rekapitulasi grafik batang, omzet, pembelian, dan ringkasan performa periode.
- **Laporan Saldo**: Posisi kekayaan kas bersih (`Total Kas + Piutang - Hutang`) dan rincian saldo tiap Cashbox.
- **Upload / Ekspor Laporan CSV**: Ekspor ringkasan penjualan & cashbox ke file `.csv` untuk dibagikan ke Google Drive, Email, WhatsApp, atau disimpan ke perangkat.

---

### 6. Multi-Perangkat Jaringan Lokal (Server & Client LAN)
Menghubungkan beberapa perangkat kasir dalam satu jaringan Wi-Fi atau Hotspot **tanpa memerlukan koneksi internet**:
- **Mode Server (Foreground Service)**:
  - Menjalankan HTTP server lokal di perangkat utama (`LanServerService`) lengkap dengan token autentikasi LAN dan port terkonfigurasi (default `8765`).
  - Tetap berjalan di latar belakang meskipun aplikasi ditutup atau berpindah ke aplikasi lain.
  - Memproses transaksi dari perangkat Client secara atomik: membuat nomor antrian bebas bentrok, mencatat penjualan, dan memotong stok langsung di database Server.
- **Mode Client**:
  - Sinkronisasi **18 tabel SQLite secara real-time** ke seluruh menu aplikasi.
  - Mendukung tarik snapshot database penuh (*Pull*) maupun kirim data (*Push*) serta pemantauan log aktivitas sinkronisasi.

---

### 7. Integrasi Database Cloud PythonAnywhere
Kelola salinan penuh database SQLite (`kasirku_pos.db`) langsung ke akun **PythonAnywhere** melalui koneksi **HTTPS**:
- **Dua Metode Koneksi**:
  1. **Files API PythonAnywhere** (mendukung server **Global US** `www.pythonanywhere.com` dan **Eropa EU** `eu.pythonanywhere.com`).
  2. **Web App API (Flask)** menggunakan backend siap deploy di folder `backend/`.
- **Sinkronisasi & Pulihkan Langsung Tanpa Restart**:
  - **Upload Database Lokal** ke PythonAnywhere dengan validasi header SQLite.
  - **SQLite Explorer**: Melihat daftar tabel, jumlah baris, serta menjalankan query baca-saja (`SELECT`, `PRAGMA`, `WITH`, `EXPLAIN`).
  - **Auto Upload** otomatis saat terjadi perubahan transaksi/data lokal.
  - **Auto Pulihkan Saat Aplikasi Dibuka** secara *in-place* tanpa menutup aplikasi.
  - **Auto Download & Pulihkan Berkala**: Memantau pembaruan database di PythonAnywhere secara periodik menggunakan perbandingan hash **SHA-256** dan menerapkan pemulihan langsung ke database aktif tanpa restart aplikasi.
  - **Download & Pulihkan Langsung (Tanpa Restart)**: Tombol satu ketuk untuk mengunduh snapshot terbaru dari PythonAnywhere dan memperbarui seluruh data aktif seketika.

---

### 8. Pengaturan Toko, Tema & Backup Lokal
- **Pengaturan Toko & Lokasi Toko**: Nama toko, tagline, telepon, email, footer struk, serta alamat dengan fitur ambil koordinat GPS otomatis.
- **Logo Toko, Logo Struk & Tanda Tangan Digital**: Unggah gambar logo dari galeri dan buat tanda tangan digital langsung di kanvas layar untuk dicetak pada faktur/nota.
- **Pengaturan Mode**: Tema **Ikuti Sistem**, **Terang (Light)**, atau **Gelap (Dark)** serta layout POS.
- **Transfer Data (Backup & Restore Lokal)**:
  - Cadangkan dan pulihkan database **SQLite utuh (`.db`)** ke/dari penyimpanan perangkat.
  - Ekspor dan impor data master dalam format **JSON (`.json`)**.
- **Reset Data**: Hapus riwayat transaksi saja (produk, kontak, dan operator tetap aman) atau **Factory Reset** seluruh database.

---

## Teknologi & Arsitektur

| Komponen | Teknologi |
| --- | --- |
| **Bahasa & UI** | Kotlin, Jetpack Compose (Material Design 3), Navigation Compose |
| **Arsitektur & State** | MVVM (`PosViewModel`, `PosRepository`), Kotlin Coroutines & StateFlow |
| **Database Lokal** | Room Database (SQLite, 18 entitas/tabel, KSP) |
| **Pemindai Barcode** | Android CameraX + Google ML Kit Barcode Scanning |
| **Jaringan & Cloud** | OkHttp, HTTP LAN Server lokal (`LanHttpServer` + `LanServerService`) |
| **Media & Pencetakan** | Coil Compose, Bluetooth SPP (`ESC/POS`), Android `PdfDocument`, `FileProvider` |
| **Backend Opsional** | Python Flask (`backend/`) dengan `wsgi.py` siap pakai untuk PythonAnywhere |
| **Minimum / Target SDK** | Android API 24 (Android 7.0) — Target SDK 36 |

---

## Struktur Direktori Utama

```text
├── app/
│   └── src/
│       ├── main/java/com/kasirkupos/
│       │   ├── data/local/          # Entity Room (18 tabel), DAO, AppDatabase
│       │   ├── data/repository/     # PosRepository & transaksi atomik
│       │   ├── ui/navigation/       # AppScreen & RoleMenuDefaults
│       │   ├── ui/screens/          # Layar POS, Produk, Keuangan, Laporan, LAN, PythonAnywhere
│       │   ├── ui/viewmodel/        # PosViewModel & manajemen state
│       │   └── util/                # Printer Bluetooth, PDF, Share Nota, LAN Server, PythonAnywhere
│       └── test/                    # Unit test & Robolectric test
├── backend/                         # Backend Flask API & sinkronisasi SQLite PythonAnywhere
└── .github/workflows/               # Pipeline CI/CD & release automation GitHub Actions
```

---

## Menjalankan & Build Proyek

### 1. Aplikasi Android
Prasyarat: **JDK 21** dan **Android SDK**.

```bash
# Salin template environment jika diperlukan
cp .env.example .env

# Jalankan unit test
./gradlew :app:testDebugUnitTest

# Build APK Debug
./gradlew :app:assembleDebug
```

Hasil build APK Debug tersedia di:
`app/build/outputs/apk/debug/`

### 2. Backend Flask PythonAnywhere (Opsional — untuk Mode Web App API)
Lihat panduan lengkap di [`backend/README.md`](backend/README.md). 
atau [`backend/README_PYTHONANYWHERE.md`](backend/README_PYTHONANYWHERE.md). 
Secara ringkas:
```bash
cd backend
python3 -m venv .venv
source .venv/bin/activate
pip install -r requirements.txt
cp .env.example .env
# Isi KASIRKU_API_TOKEN pada file .env
python app.py
```

---

## GitHub Actions Workflows (CI/CD & Release)

Repositori ini dilengkapi 3 workflow otomatis di `.github/workflows/`:

1. **`android.yml` (`Android CI & Build KasirKu POS`)**
   - Berjalan pada `push` dan `pull_request` ke branch `main` / `master` (serta `workflow_dispatch`).
   - Menjalankan `:app:testDebugUnitTest` dan membangun Debug APK.
2. **`release-on-tag.yml` (`Release on Tag`)**
   - Berjalan otomatis saat mendorong **tag** Git (contoh: `git tag v1.0.0 && git push origin v1.0.0`) atau via `workflow_dispatch`.
   - Menjalankan unit test, membangun **Release APK & AAB** bertanda tangan (*signed*), serta membuat/memperbarui **GitHub Release** pada tag tersebut.
3. **`debug-on-tag.yml` (`Debug on Tag`)**
   - Berjalan otomatis saat mendorong **tag** Git atau via `workflow_dispatch`.
   - Menjalankan unit test, membangun **Debug APK**, dan mengunggah file `.apk` debug langsung ke **GitHub Release** milik tag yang sama.

### GitHub Secrets untuk Release Signing
Agar workflow `release-on-tag.yml` dapat menandatangani APK/AAB rilis, tambahkan secrets berikut di **Settings → Secrets and variables → Actions**:
- `KEYSTORE_BASE64` — Isi file keystore `.jks` yang telah di-encode Base64.
- `STORE_PASSWORD` — Password keystore.
- `KEY_PASSWORD` — Password key alias `upload`.

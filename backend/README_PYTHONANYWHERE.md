# KasirKu POS — Panduan Upload ke PythonAnywhere

Struktur folder di dalam paket ini sudah disiapkan satu project agar langsung bisa diunggah ke PythonAnywhere:

```text
kasirku_pos/
├── app.py
├── db.py
├── schema.py
├── security.py
├── wsgi.py
├── requirements.txt
├── .env.example
└── templates/
    └── index.html
```

## Langkah Deploy di PythonAnywhere

1. **Upload & Ekstrak Project**
   - Unggah file zip ke direktori misalnya `/home/<username>/kasirku_pos` lalu ekstrak.
2. **Install Dependensi**
   - Buka **Bash console** di PythonAnywhere:
     ```bash
     cd ~/kasirku_pos
     pip install --user -r requirements.txt
     ```
3. **Konfigurasi Web App & WSGI**
   - Di tab **Web**, arahkan **Source code** ke `/home/<username>/kasirku_pos` dan **Working directory** ke `/home/<username>/kasirku_pos`.
   - Pada file **WSGI configuration file** di tab Web, pastikan mengarah ke aplikasi `application` dari `wsgi.py` (atau tambahkan `os.environ["KASIRKU_API_TOKEN"] = "TOKEN_ANDA"` dan `os.environ["KASIRKU_DB_PATH"] = "/home/<username>/kasirku_pos/data/kasirku_pos.db"`).
4. **Reload Web App**
   - Klik tombol **Reload** di tab **Web**, lalu buka URL aplikasi Anda (`https://<username>.pythonanywhere.com/`).
   - Klik **Token / Koneksi** pada header untuk memasukkan `KASIRKU_API_TOKEN` (jika memakai API/Bearer token, server juga menyimpan status login session untuk browser same-origin).

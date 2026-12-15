# Monorepo Aplikasi Pemesanan Makanan Restoran (`/webserver` & `/apli`)

Aplikasi Android pemesanan makanan restoran untuk pelayan beserta backend REST API berbasis **Spring Boot 4.2** dan **MySQL 8.4**, dideploy menggunakan **Docker Compose** dengan sidecar **Tailscale Funnel** (HTTPS publik).

## Struktur Monorepo

- [`/webserver`](./webserver) — REST API Spring Boot `4.2.0` (Java 21) + MySQL `8.4` + konfigurasi Docker Compose & sidecar Tailscale Funnel.
- [`/apli`](./apli) — Aplikasi Android (`minSdk = 26`, Kotlin, Jetpack Compose Material 3, Retrofit + OkHttp + Gson).
- [`DOCUMENTATION.md`](./DOCUMENTATION.md) — Dokumentasi teknis kode sumber untuk `/webserver` dan `/apli`.
- [`PLANS.md`](./PLANS.md) — Rencana implementasi bertahap monorepo.
- [`AGENTS.md`](./AGENTS.md) — Aturan kerja pengembangan repositori.

---

## 1. Menjalankan Backend (`/webserver`) dengan Docker & Tailscale Funnel

### Prasyarat
1. **Docker** dan **Docker Compose** sudah terpasang.
2. Pada **Tailscale Admin Console**:
   - Aktifkan **MagicDNS** dan **HTTPS Certificates** pada menu *DNS*.
   - Tambahkan atribut **`funnel`** pada *Access Controls (ACLs)* (`nodeAttrs`) untuk akun/tag node Anda.
   - Buat **Auth Key** (`tskey-auth-...`) pada menu *Settings → Keys*.

### Langkah Deployment
1. Masuk ke direktori `webserver` dan salin berkas `.env.example` menjadi `.env`:
   ```bash
   cd webserver
   cp .env.example .env
   ```
   *(Di PowerShell: `Copy-Item .env.example .env`)*
2. Edit `webserver/.env` (berkas ini diabaikan oleh Git agar tidak ada kata sandi tersimpan di repositori) dan isi nilai berikut:
   - `TS_AUTHKEY` — Auth key Tailscale Anda.
   - `TS_HOSTNAME` — Nama host node Tailscale (default: `restoran-api`).
   - `MYSQL_ROOT_PASSWORD` & `DB_PASSWORD` — Kata sandi database MySQL.
   - `APP_AUTH_USER` & `APP_AUTH_PASSWORD` — Akun uji HTTP Basic Auth untuk aplikasi Android (contoh username: `pelayan`).
3. Jalankan stack kontainer:
   ```bash
   docker compose up -d --build
   ```
4. Periksa domain HTTPS publik Tailscale Funnel Anda (`https://<TS_HOSTNAME>.<tailnet>.ts.net/`):
   ```bash
   docker compose logs tailscale
   ```
   Skema database (`01-schema.sql`) dan data awal menu (`M01` Nasi Goreng, `M02` Mie Ayam, `M03` Es Teh pada `02-menu-contoh.sql`) dimuat otomatis saat volume MySQL pertama kali dibuat.

### Kontrak Endpoint REST API
Seluruh endpoint `/api/**` wajib menyertakan header **HTTP Basic Auth** dan mengembalikan JSON (`Cache-Control: no-store`):

| Metode | Jalur | Keterangan |
| :--- | :--- | :--- |
| `GET` | `/api/menu` | Daftar makanan aktif (`200`). |
| `GET` | `/api/pesanan` | Hingga 50 pesanan terbaru (`200`), mendukung `?sebelum=<id>` serta `?tanggal_awal=YYYY-MM-DD&tanggal_akhir=YYYY-MM-DD`. |
| `GET` | `/api/pesanan/{id}` | Detail pesanan beserta item, subtotal, dan `total_rupiah` (`200` / `404`). |
| `POST` | `/api/pesanan` | Membuat pesanan baru dengan `Content-Type: application/json` dan `Idempotency-Key` (`201` baru, `200` pengulangan identik, `409` konflik kunci). |
| `PATCH` | `/api/pesanan/{id}` | Mengubah status pesanan: `baru → diproses \| dibatalkan`, `diproses → selesai` (`200` / `409`). |

---

## 2. Menjalankan Aplikasi Android (`/apli`) & Memasukkan Akun Uji

### Langkah Menjalankan di Android Studio
1. Buka **Android Studio**, pilih **Open**, lalu arahkan ke folder **`apli`** (`d:\KULIAH\Bergerak_Repo\UAS\apli`).
2. Tunggu proses **Gradle Sync** selesai.
3. Pilih perangkat Android fisik atau Emulator (`API 26+`), lalu tekan **Run (`▶`)** — atau bangun APK debug melalui terminal:
   ```powershell
   cd apli
   .\gradlew.bat assembleDebug
   ```
   *(APK debug dihasilkan di `apli/app/build/outputs/apk/debug/app-debug.apk`.)*

### Cara Memasukkan Alamat API dan Akun Uji
Sesuai panduan keamanan, **tidak ada kata sandi yang disimpan di dalam kode, APK, penyimpanan lokal, maupun log**:
1. Saat aplikasi dibuka, layar **Login (`Restoran — Pelayan`)** akan tampil.
2. Pada kolom **Alamat Dasar API**, masukkan URL HTTPS Tailscale Funnel server Anda, misalnya:
   ```text
   https://restoran-api.<tailnet-anda>.ts.net/
   ```
   *(Catatan: Varian `debug` juga mengizinkan HTTP lokal seperti `http://10.0.2.2:8080/` untuk pengujian emulator lokal, sedangkan varian `release` mewajibkan HTTPS.)*
3. Masukkan **Username Basic Auth** dan **Kata Sandi** sesuai nilai `APP_AUTH_USER` dan `APP_AUTH_PASSWORD` yang dikonfigurasi pada server.
4. Tekan **Masuk**. Aplikasi akan memverifikasi kredensial melalui `GET api/menu` dan menyimpan sesi hanya di memori (RAM) selama aplikasi berjalan. Tekan **Keluar** di pojok kanan atas kapan saja untuk menghapus sesi dari memori.

---

## 3. Penentuan Tanggal & Perhitungan Statistik Harian

- Server menyimpan dan mengirimkan kolom `dibuat_pada` dalam standar **UTC ISO-8601** (contoh: `2026-12-15T06:00:00Z`).
- Pada tab **Statistik**, aplikasi Android:
  1. Memuat seluruh halaman `GET api/pesanan` mengikuti kursor `sebelum_berikutnya` hingga `null`.
  2. Melakukan deduplikasi ID pesanan agar setiap ID hanya dihitung satu kali.
  3. Mengonversi setiap timestamp UTC ke zona waktu pelaporan **`Asia/Jakarta` (WIB, UTC+7)** dan mencocokkannya dengan tanggal yang dipilih pengguna.
  4. Menghitung total pesanan serta rincian per status (`baru`, `diproses`, `selesai`, `dibatalkan`).
  5. Mengambil `GET api/pesanan/{id}` untuk setiap pesanan berstatus `selesai` pada tanggal tersebut guna menjumlahkan `total_rupiah`.
  6. Jika salah satu halaman atau detail gagal dimuat, perhitungan dibatalkan dan pesan kesalahan + tombol **Coba Lagi** ditampilkan agar data parsial tidak dianggap lengkap. Jika tidak ada pesanan pada tanggal terpilih, aplikasi menampilkan jumlah `0` dan `Rp0`.

---

## 4. Pengujian Otomatis & Skenario Uji Minimum

### Menjalankan Unit / Slice Test
- **Backend (`/webserver`)**:
  ```powershell
  cd webserver
  .\mvnw.cmd test
  ```
- **Android (`/apli`)**:
  ```powershell
  cd apli
  .\gradlew.bat testDebugUnitTest
  ```

### Daftar Cek 8 Skenario Uji Minimum
1. **Memuat menu**: Masuk dengan akun uji → tab **Menu** menampilkan daftar makanan aktif beserta harga dalam format Rupiah (`Rp22.000`).
2. **Membuat pesanan**: Tambah item di tab **Pesanan Baru**, isi nomor meja (`1–999`), tekan **Kirim Pesanan** → kartu respons menampilkan `HTTP 201`, `ID Pesanan`, status `baru`, dan `Total`.
3. **Mengulang POST (Idempotensi)**: Tekan tombol **Ulangi POST Kunci Sama (Uji Idempotensi 200)** pada kartu respons → server mengembalikan `HTTP 200` dengan `ID Pesanan` yang sama tanpa menggandakan pesanan.
4. **Riwayat dan detail**: Buka tab **Riwayat**, ketuk salah satu pesanan untuk melihat rincian item, subtotal, dan total; gunakan tombol **Muat Halaman Berikutnya** bila pesanan melebihi 50 baris (tanpa ID ganda).
5. **Mengubah status**: Uji transisi `baru → diproses → selesai` pada satu pesanan dan `baru → dibatalkan` pada pesanan lain (melalui detail riwayat atau tab **Update Status**).
6. **Memvalidasi masukan**: Masukkan nomor meja `0` atau `1000` (atau porsi di luar `1–999`) → aplikasi menolak masukan secara lokal sebelum mengirim request.
7. **Menangani kegagalan**: Uji kata sandi salah di layar Login (`401` pesan autentikasi) dan matikan jaringan saat memuat ulang menu/riwayat (muncul tombol **Coba Lagi** dengan data terakhir tetap tampil).
8. **Statistik harian**: Pilih tanggal hari ini lalu tekan **Tampilkan** (cocokkan jumlah per status dan nilai pesanan `selesai`), lalu pilih tanggal kosong tanpa pesanan (menampilkan `0` pesanan dan `Rp0`).

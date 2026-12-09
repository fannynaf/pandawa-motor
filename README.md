# PANDAWA MOTOR

Aplikasi desktop e-commerce sparepart dan operasional bengkel mobil PT. Pandawa Motor Kemakmuran. JavaFX untuk aplikasi, Spring Boot untuk API, MySQL 8.4 untuk transaksi, dan GitHub Actions untuk build dan pengujian.

## Buka aplikasinya di Windows

1. Unduh **PANDAWA-MOTOR-Windows-x64.zip** dari [GitHub Releases](https://github.com/fannynaf/pandawa-motor/releases/latest).
2. Ekstrak seluruh isi ZIP. Buka folder **PANDAWA-MOTOR**, lalu klik dua kali **PANDAWA-MOTOR.exe**.
3. Tunggu penyiapan MySQL saat pembukaan pertama. Koneksi internet diperlukan untuk mengunduh distribusi resmi MySQL. Runtime Java sudah disertakan.
4. Buat akun administrator dengan kata sandi minimal 10 karakter. Pada pembukaan berikutnya, masuk menggunakan akun tersebut.

Untuk latihan, buka **PANDAWA-MOTOR-DEMO.cmd** dari folder yang sama. Mode ini memakai database terpisah berisi pelanggan, kendaraan, pemasok, stok dan booking contoh. Setelah membuat akun admin demo, akun `demo.kasir`, `demo.mekanik`, dan `demo.pelanggan` memakai kata sandi yang kamu buat pada setup demo.

Paket membutuhkan Windows 64-bit. Jika Windows menampilkan pesan bahwa `VCRUNTIME140.dll` atau `MSVCP140.dll` tidak ditemukan, pasang [Microsoft Visual C++ Redistributable x64](https://learn.microsoft.com/en-us/cpp/windows/latest-supported-vc-redist). Catatan startup tersimpan di `%LOCALAPPDATA%\PandawaMotor\logs`.

## Mulai mengelola bengkel

| Pekerjaan | Alur di aplikasi |
|---|---|
| Pengaturan awal | Buat akun di **Pengguna**, tinjau profil perusahaan, isi harga layanan, dan buat data produk. |
| Pengadaan dan stok | **Pemasok → Pembelian → Buat PO → Pesan → Terima barang**. Untuk saldo pembukaan, gunakan **Persediaan → Penyesuaian stok**. |
| Penjualan kasir | **Sesi kas → Buka sesi**, lalu **Katalog → Transaksi POS**. Masukkan barang, jumlah, dan pembayaran. Buka **Invoice** untuk pembayaran lanjutan atau cetak. |
| Self-service | Pelanggan masuk dengan akun pelanggan, memilih sparepart, lalu membuka **Keranjang → Checkout**. Kasir mengonfirmasi pesanan, mencatat pembayaran dan menyerahkan barang. |
| Booking servis | Masukkan data pelanggan dan kendaraan. Tambahkan shift mekanik, ajukan booking, konfirmasi area dan mekanik, lalu **Check-in**. |
| Servis langsung | Buka **Work order → Servis datang langsung**, tugaskan mekanik, catat inspeksi dan buat estimasi. Catat persetujuan pelanggan, lanjutkan pengerjaan sampai lulus QC, kemudian tagih lewat invoice. |
| Keuangan | Buka **Ringkasan** untuk pendapatan, biaya, piutang, dan stok minimum. Gunakan **Pengeluaran**, **Sesi kas**, dan ekspor CSV untuk rekap. |
| Cadangan | Owner atau Super Admin memilih **Cadangkan database** pada paket Windows. Simpan SQL hasil cadangan di penyimpanan pengelola. |

QRIS tersedia sebagai simulasi terlabel. Pembayaran transfer dicatat oleh petugas setelah memeriksa bukti transfer. Laporan kas mengecualikan pembayaran QRIS simulasi. Harga dan durasi resmi diinput oleh bengkel. Logo, galeri, dan legalitas diisi lewat pengaturan setelah aset disetujui.

## Jalankan dari source code

Butuh JDK 21, Maven 3.9+, dan MySQL 8.4. Docker Compose menyediakan konfigurasi database lokal untuk pengembangan.

```bash
cp .env.example .env
# Isi DB_PASSWORD dan MYSQL_ROOT_PASSWORD dengan nilai berbeda di .env.
docker compose up -d --wait
mvn -B -ntp clean verify
```

Atur `DB_PASSWORD` di lingkungan proses Java dengan nilai yang sama dari `.env`. Untuk instalasi kosong, buat kunci rahasia `PANDAWA_BOOTSTRAP_KEY` dan set dengan nilai sama pada proses backend dan desktop. Flyway membuat skema saat backend dimulai.

```bash
java -jar pandawa-backend/target/pandawa-backend-0.2.0.jar
# Buka terminal kedua dengan PANDAWA_BOOTSTRAP_KEY yang sama pada setup pertama.
mvn -pl pandawa-desktop javafx:run
```

MySQL pengembangan memakai port 3307, dan API memakai port 8080. Sesuaikan `DB_URL`, `DB_USER`, `SERVER_PORT`, dan `PANDAWA_API_URL` bila berbeda. Setelah akun admin dibuat, endpoint setup terkunci. Hapus kunci bootstrap dari konfigurasi server pengembangan setelah setup.

Untuk beberapa komputer, siapkan MySQL dan backend bersama dengan transport HTTPS yang tepercaya, lalu arahkan klien JavaFX ke alamat API yang sama. Paket Windows bawaan untuk satu komputer dan menyimpan database secara lokal.

## Dokumentasi

- [Analisis sistem](docs/SYSTEM_ANALYSIS.md)
- [Profil perusahaan](docs/COMPANY_PROFILE.md)
- [Alur dan use case](docs/USE_CASE.md)
- [ERD awal](docs/ERD.md) dan [aturan database](docs/DATABASE_DESIGN.md)
- [API dan pengujian](docs/API_DOCUMENTATION.md)
- [Backup dan pemulihan](docs/BACKUP.md)

Tes GitHub Actions menjalankan transaksi penjualan dan servis di MySQL, memeriksa hak akses, saldo stok, pembayaran parsial dan konflik jadwal. Job Windows membuat aplikasi portabel dan menguji startup MySQL dan backend dua kali dalam direktori data yang sama.

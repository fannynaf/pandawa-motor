# Analisis sistem PANDAWA MOTOR

## Tujuan dan ruang lingkup

PANDAWA MOTOR menggabungkan penjualan sparepart dan operasional bengkel mobil PT. Pandawa Motor Kemakmuran. Rancangan menangani risiko selisih stok, bentrok jadwal, penagihan ganda, dan riwayat servis yang tersebar. Risiko tersebut merupakan sasaran desain yang perlu divalidasi dengan pengguna bengkel.

Aplikasi JavaFX dapat digunakan di satu komputer atau pada beberapa komputer melalui LAN. Pelanggan dapat memesan sparepart dan servis dari terminal bengkel. Akses dari internet memerlukan frontend dan konfigurasi jaringan tersendiri. Laporan mencakup operasional dan keuangan manajerial. QRIS pada rancangan ini merupakan simulasi berlabel DEMO.

## Kebutuhan fungsional

| ID | Modul | Hasil yang harus dapat diperiksa |
|---|---|---|
| FR-01 | Akun dan izin | Akun aktif dapat masuk, keluar, dan mengganti password. Backend menerapkan peran, izin, serta pembatasan per data. |
| FR-02 | Profil perusahaan | Identitas, kontak, layanan, referensi klien, galeri dan logo terpusat. Legalitas hanya dapat diakses oleh petugas berizin. |
| FR-03 | Katalog dan e-commerce | Cari sparepart berdasarkan SKU, barcode, kategori, merek, harga dan kompatibilitas. Simpan keranjang, checkout, voucher, riwayat dan ulasan terverifikasi. |
| FR-04 | Kasir | Buka dan tutup sesi, kelola kas masuk/keluar, catat tunai/transfer/QRIS demo, terima pembayaran parsial, terbitkan dan cetak invoice. |
| FR-05 | Persediaan | Perbarui saldo dan mutasi untuk terima, jual, pakai, retur, transfer dan penyesuaian. Laporkan ketersediaan, nilai persediaan dan stok minimum. |
| FR-06 | Supplier dan pembelian | Buat pesanan, terima sebagian atau penuh, lacak sisa, dan tambah stok hanya ketika barang diterima. |
| FR-07 | Pelanggan dan kendaraan | Kelola kontak, alamat, kendaraan dan riwayat. Batasi akun pelanggan pada data yang dimilikinya. |
| FR-08 | Booking | Pilih layanan dan waktu, konfirmasi alokasi kendaraan, bay dan mekanik, lalu catat check-in, batal, selesai atau no-show. |
| FR-09 | Work order | Catat penerimaan, foto, inspeksi, estimasi dan persetujuan. Tugaskan mekanik, catat pemakaian barang, quality check dan serah terima. |
| FR-10 | Dashboard dan laporan | Ambil KPI dari database. Filter periode dan ekspor CSV/XLSX, cetak dokumen dengan profil perusahaan. |
| FR-11 | Keuangan | Rekonsiliasi invoice, pembayaran, refund, piutang, kas, HPP dan biaya. Pisahkan omzet dari kas yang diterima. |
| FR-12 | Audit dan pengingat | Rekam perubahan penting, seperti status, pembatalan, refund dan penyesuaian stok. Kirim pengingat internal tanpa duplikasi. |

## Peran dan akses

| Modul | Super Admin | Owner / Admin | Kasir | Mekanik | Pelanggan |
|---|---|---|---|---|---|
| Akun dan izin | Kelola | Kelola akun operasional sesuai izin | Akun sendiri | Akun sendiri | Akun sendiri |
| Profil dan aset | Kelola | Kelola sesuai izin | Lihat profil publik | Lihat profil publik | Lihat profil publik |
| Legalitas | Kelola | Kelola sesuai izin | — | — | — |
| Katalog | Kelola | Kelola | Lihat | Lihat | Lihat |
| Stok dan pembelian | Kelola | Kelola | Lihat ketersediaan | Catat sparepart dari WO ditugaskan | Lihat stok tersedia |
| Pelanggan dan kendaraan | Kelola | Kelola | Kelola operasional | Lihat data servis yang ditugaskan | Data sendiri |
| Booking | Kelola | Kelola | Kelola operasional | Lihat jadwal sendiri | Ajukan dan lihat milik sendiri |
| Work order | Kelola | Kelola | Check-in dan tagihan | Kelola pekerjaan ditugaskan | Ringkasan milik sendiri |
| POS, bayar dan refund | Kelola | Kelola dan otorisasi refund | Kasir dan pembayaran | — | Pesanan dan pembayaran sendiri |
| Laporan dan audit | Semua | Laporan dan audit operasional | Rekap sesi sendiri | Performa sendiri | — |

Owner tidak mendelegasikan izin Super Admin. UI mengikuti akses, sedangkan backend memverifikasi peran dan kepemilikan dengan identitas sesi untuk setiap tindakan.

## Arsitektur

```mermaid
flowchart LR
  client["JavaFX 21 · FXML · CSS"] -->|REST JSON| api["Spring Boot 3 · Spring Security"]
  api --> services["Service · validasi · transaksi"]
  services --> repositories["Spring Data JPA / query terkontrol"]
  repositories --> database[("MySQL 8 · InnoDB · Flyway")]
  services --> assets["Penyimpanan media privat"]
  services --> reports["JasperReports · Apache POI · CSV"]
```

Repositori Maven terdiri dari `pandawa-backend` dan `pandawa-desktop`. JavaFX mengakses API melalui HTTP client dengan timeout dan pekerjaan jaringan di luar thread UI. API membentuk DTO sesuai peran. Logika transaksi berada di lapisan layanan. Migrasi Flyway menjadi sumber skema. Pada localhost starter mendengarkan di loopback. Akses antarperangkat menggunakan HTTPS dengan sertifikat tepercaya dan konfigurasi alamat server sesuai pemasangan.

Kontrak REST tahap implementasi mencakup `/api/auth`, `/api/products`, `/api/inventory`, `/api/purchases`, `/api/pos/transactions`, `/api/orders`, `/api/customers`, `/api/bookings`, `/api/work-orders`, `/api/company-profile` dan `/api/reports`. Daftar menggunakan pagination, urutan stabil dan filter terbatas. API menggunakan 401 untuk sesi yang tidak valid, 403 akses tidak berizin, 409 konflik stok/jadwal/versi, dan kesalahan validasi terstruktur. Pengambilan objek pelanggan dibatasi oleh kepemilikan. Starter menjalankan endpoint operasional `GET /actuator/health`.

## Kebutuhan nonfungsional

- Kata sandi di-hash dengan BCrypt. Sesi individu kedaluwarsa, dapat dicabut, dan tidak disimpan dalam log. Konfigurasi rahasia berada di luar Git.
- Produk, transaksi, booking, dan riwayat dapat ditelusuri melalui ID unik. Catatan finansial serta mutasi dipertahankan untuk audit.
- Simpan waktu transaksi dalam UTC dan presentasikan dalam zona Asia/Jakarta. Gunakan IDR dan `BigDecimal` untuk nominal.
- Publikasi profil, media dan referensi klien mengikuti izin serta status masing-masing. Dokumen legal, rekening, serta data demo internal dijaga di luar repositori publik.
- Lakukan backup MySQL dan media. Uji pemulihan pada lingkungan terisolasi. Kapasitas, target pemulihan, dan retensi disepakati sebelum produksi.
- Pisahkan data DEMO dari profil produksi. Ukur waktu respon dengan pagination dan data representatif sebelum menentukan SLA.

## Kriteria penerimaan

1. Dua pembelian serentak untuk stok satu unit menghasilkan tepat satu keberhasilan. Stok dan riwayat mutasi cocok.
2. Booking terkonfirmasi bertumpuk untuk kendaraan, bay, atau mekanik yang sama ditolak. Booking berjajar dengan akhir sama dengan awal berikutnya diterima.
3. Mencoba ulang permintaan bayar yang sama mengembalikan hasil awal. Dua pembayaran parsial yang sah mengurangi piutang satu kali per pembayaran.
4. Batas izin berlaku di API. Pelanggan tidak dapat membaca data pelanggan lain dan mekanik hanya dapat mengubah work order yang ditugaskan.
5. Nama, harga snapshot, dan kontak pada invoice lama tetap sama setelah master data diperbarui.
6. Work order berjalan dari check-in sampai quality check, riwayat servis, invoice, dan pembayaran tanpa memasukkan biaya dua kali.
7. CI membangun dua modul dan memverifikasi MySQL. Sebelum rilis, alur aplikasi, restore cadangan, dan installer Windows diverifikasi.

Persetujuan Fase 1 mendahului desain UI/UX Fase 2. Periksa [rancangan use case](USE_CASE.md), [ERD](ERD.md), dan [aturan database](DATABASE_DESIGN.md).

# Use case dan alur operasional

```mermaid
flowchart LR
  SA["Super Admin"] --> user(("Kelola akun, izin, audit"))
  OW["Owner / Admin"] --> stock(("Kelola stok dan pembelian"))
  OW --> company(("Kelola profil perusahaan"))
  OW --> report(("Lihat laporan"))
  cashier["Kasir"] --> pos(("POS dan pembayaran"))
  cashier --> booking(("Booking dan penerimaan"))
  cashier --> customer(("Kelola pelanggan dan kendaraan"))
  mechanic["Mekanik"] --> wo(("Kerjakan work order"))
  customerRole["Pelanggan"] --> booking
  customerRole --> cart(("Katalog, checkout dan riwayat sendiri"))
  SA --> company
  SA --> report
```

| Use case | Aktor dan prasyarat | Jalur utama | Pengecualian |
|---|---|---|---|
| UC-01 Login | Semua pengguna, akun aktif | Backend verifikasi BCrypt, buat sesi, kirim izin efektif | Kredensial salah atau akun nonaktif ditolak. |
| UC-02 Checkout | Pelanggan terdaftar atau kasir dengan sesi POS untuk tunai | Pilih barang, hitung harga dari server, kunci stok, buat order lalu invoice | Stok kurang, voucher kedaluwarsa, atau hasil permintaan ulang dikembalikan tanpa pencatatan ganda. |
| UC-03 Pembayaran | Kasir dan invoice aktif | Kunci invoice, validasi piutang, catat sumber pembayaran, perbarui status lunas | Bukti transfer belum valid, kelebihan bayar, atau sesi kas tutup. |
| UC-04 Terima PO | Owner / Admin berizin, PO telah dipesan | Cocokkan penerimaan, simpan per item dan lokasi, tambah saldo serta mutasi | Kuantitas melebihi sisa atau PO dibatalkan. |
| UC-05 Booking | Pelanggan pemilik kendaraan atau kasir | Ajukan layanan dan waktu, cek kapasitas, tentukan mekanik dan bay, konfirmasi | Konflik waktu, jadwal mekanik di luar shift atau data layanan belum lengkap. |
| UC-06 Pengerjaan | Kasir check-in, mekanik ditugaskan dan pekerjaan tersedia | Rekam kondisi, diagnosa, estimasi berversi, persetujuan, pengerjaan, QC dan penagihan | Estimasi ditolak, stok kosong, hasil QC gagal, atau transaksi perlu dibalik. |
| UC-07 Profil | Owner atau Super Admin sesuai izin | Perbarui profil, kontak dan aset, simpan audit, tampilkan di aplikasi | Media gagal validasi atau pengguna tidak punya akses legalitas. |
| UC-08 Tutup kas | Kasir pemilik sesi aktif | Hitung tunai bersih, isi kas aktual, simpan selisih dan tutup sesi | Catatan pembayaran sedang diproses, pencatatan mutasi kas ditolak setelah tutup. |
| UC-09 Laporan | Super Admin, Owner/Admin, atau akses terbatas sesuai peran | Pilih periode, baca invoice, HPP dan pembayaran secara terpisah, ekspor | Periode tidak valid atau akses cakupan ditolak. |
| UC-10 Ulasan | Pelanggan pemilik item pesanan terpenuhi | Verifikasi invoice, produk yang dibeli dan kuota satu review per item | Pesanan belum terpenuhi, dibatalkan atau ulasan sudah ada. |

## Penjualan dan pembayaran

```mermaid
flowchart TD
  A["Pilih produk"] --> B["Validasi harga, jumlah, izin dan voucher"]
  B --> C{"Stok cukup?"}
  C -->|Tidak| D["Kembalikan konflik dan jumlah tersedia"]
  C -->|Ya| E["Buat order dan invoice; reservasi stok atau serahkan langsung"]
  E --> F["Catat pembayaran"]
  F --> G{"Tagihan lunas?"}
  G -->|Belum| H["Tampilkan sisa piutang"]
  G -->|Ya| I["Terbitkan bukti pelunasan"]
  E --> J["Saat barang diserahkan, konsumsi reservasi dan simpan mutasi"]
```

## Booking dan pekerjaan bengkel

```mermaid
flowchart TD
  A["Ajukan booking"] --> B["Validasi ulang kendaraan, bay, mekanik dan rentang waktu"]
  B --> C{"Kapasitas tersedia?"}
  C -->|Tidak| D["Ajukan waktu lain"]
  C -->|Ya| E["Konfirmasi dan check-in"]
  E --> F["Buka work order dan lakukan inspeksi"]
  F --> G["Kirim estimasi berversi"]
  G --> H{"Diterima pelanggan?"}
  H -->|Tidak| I["Revisi estimasi atau batalkan"]
  I -->|Revisi| G
  H -->|Ya| J["Kerjakan servis dan catat pemakaian sparepart"]
  J --> K{"QC lulus?"}
  K -->|Tidak| J
  K -->|Ya| L["Tutup work order, terbitkan invoice, dan simpan riwayat"]
```

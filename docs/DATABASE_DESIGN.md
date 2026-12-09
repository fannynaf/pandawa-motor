# Rancangan database

Target `pandawa_motor_db` menggunakan MySQL 8.4 dan skema InnoDB utf8mb4 dari konfigurasi server. `V1__initial_schema.sql` dan `V2__reference_data.sql` merupakan sumber skema fisik dan data referensi. Folder `database/` menyediakan titik masuk klien mysql untuk salinan desain. Aplikasi menggunakan Flyway untuk mencatat versi dan checksum. Buat migrasi baru untuk perubahan setelah versi ini dipakai.

| Domain | Identitas dan integritas |
|---|---|
| Akses | Username dan kode peran/izin unik. Hash password disimpan di `users`. Izin per peran ditautkan lewat `role_permissions`. |
| Master pelanggan | Customer dan pegawai dapat memiliki akun tersendiri. Nomor polisi dinormalisasi sebelum disimpan. FK komposit menjaga kesesuaian kendaraan dan pelanggan. |
| Katalog dan saldo | SKU dan barcode unik. Barang muncul per lokasi di `inventory_balances`. Produk yang sudah dirujuk dinonaktifkan. |
| Pembelian | Konfirmasi penerimaan terpisah dari PO. FK komposit memastikan setiap baris penerimaan menunjuk PO yang benar. |
| E-commerce | Keranjang aktif per pelanggan. Checkout memakai nomor order unik, ID permintaan dan snapshot. Ulasan terikat ke satu baris order. |
| Bengkel | Booking, alokasi mekanik, dan WO dipisah. Satu booking dapat melahirkan paling banyak satu WO. Estimasi dan persetujuan dicatat per versi. |
| Tagihan dan kas | Satu invoice merujuk tepat satu order atau WO. Pembayaran/refund merujuk invoice dan memakai ID permintaan unik. Satu sesi kas terbuka per kasir. |
| Profil | Rekaman `MAIN` menyimpan identitas. Kontak, klien, media dan dokumen legal memiliki akses dan siklus publikasi tersendiri. |
| Audit | Audit append-only pada jalur bisnis. Referensi aktor, entitas dan waktu dapat dicari melalui indeks. |

## Batas transaksi dan aturan layanan

1. **Stok.** Sebelum perubahan, buat saldo kosong jika perlu dan ambil kunci `FOR UPDATE` pada semua baris saldo dalam urutan `(product_id, location_id)`. Hitung tersedia sebagai stok fisik dikurangi reservasi. Dalam transaksi yang sama, simpan saldo, reservasi dan mutasi sesuai kejadian. Checkout langsung di POS menyerahkan barang, sementara pesanan self-service dapat menahan stok hingga kedaluwarsa atau dipenuhi. Konsumsi reservasi mengurangi stok dan jumlah cadangan sekaligus. Retur atau koreksi menghasilkan mutasi lawan dan alasan. Transfer menghasilkan dua mutasi berpasangan. `event_key` mencegah mutasi ulang. Penerimaan menghitung biaya rata-rata tertimbang. Saat keluar, simpan biaya saat mutasi untuk HPP.
2. **Pembelian.** Kunci baris PO, jumlahkan penerimaan terdahulu, kemudian validasi sisa kuantitas dan status. Catat penerimaan, mutasi, serta status PO dalam satu commit. Ulangi dengan ID yang sama hanya untuk payload yang sama.
3. **Jadwal.** Rentang menggunakan awal inklusif dan akhir eksklusif. Pada konfirmasi atau reschedule, kunci baris kendaraan, bay, dan mekanik dalam urutan tetap, termasuk alokasi lama ketika dipindah. Setelah memperoleh kunci, lakukan pembacaan terkini untuk konflik `existing.start < proposed.end AND existing.end > proposed.start`. Hanya booking `CONFIRMED` dan `CHECKED_IN` menahan kapasitas. Perubahan jadwal mekanik memakai kunci yang sama dan memeriksa booking terkonfirmasi. Indeks mendukung pemeriksaan. Constraints MySQL menguji durasi dan referensi, sedangkan transaksi aplikasi menjamin tidak ada konflik lintas baris.
4. **Work order.** Perubahan status harus mengikuti alur `OPEN → INSPECTION → WAITING_APPROVAL → APPROVED → IN_PROGRESS → QUALITY_CHECK → COMPLETED`. Cabang `WAITING_PARTS` kembali ke pengerjaan setelah barang tersedia. QC gagal kembali ke pengerjaan. Revisi biaya membuat versi persetujuan baru. Foto dan riwayat status direkam dengan akses terbatas pada peran dan kepemilikan.
5. **Pembayaran.** Kunci invoice dan sesi kas bila tunai. Hitung pembayaran bersih sebagai penerimaan dikurangi refund, lalu sisa tagihan sebagai total dikurangi pembayaran bersih. Satu transaksi memvalidasi sisa, menulis penerimaan/refund serta audit, dan menjaga status invoice. Refund dibatasi pada pembayaran asal dan sisa nominal yang dapat dikembalikan. Bukti transfer diverifikasi sebelum dicatat. QRIS berstatus simulasi. Tunai mencatat uang diserahkan dan nominal terpakai, dengan kembalian berupa selisih.
6. **Invoice dan laporan.** Bekukan total, identitas penagihan, dan kontak perusahaan saat penerbitan invoice. Pendapatan dihitung dari dokumen pengakuan, penerimaan kas dari pembayaran, HPP dari mutasi neto yang tertaut penjualan/WO. Pisahkan biaya operasi, pembelian persediaan, dan kas keluar untuk menghindari hitung ganda. Sesi kas menjumlahkan saldo awal, penerimaan tunai neto dan mutasi kas nonpembayaran.
7. **Perubahan dan ulang kirim.** Nomor dokumen dibuat server dan dilindungi indeks unik. Permintaan berulang dengan payload berbeda ditolak setelah dibandingkan dengan data primer atau jejak permintaan. Setiap operasi yang mengunci beberapa sumber memakai urutan tetap. Retry deadlock terbatas pada keseluruhan transaksi yang aman diulang.
8. **Retensi dan verifikasi.** Rekaman bisnis yang sudah diposting tidak dihapus secara fisik oleh aplikasi. Retur, refund, penonaktifan dan pembatalan mempertahankan jejak. Simpan backup MySQL dan media dengan akses terbatas. Verifikasi restore dan rekonsiliasi saldo di salinan database.

Semua nilai uang disimpan sebagai `DECIMAL(15,2)`. Gunakan `BigDecimal` di Java. Tetapkan pembulatan nominal secara konsisten di server. Tanggal transaksi disimpan UTC dan difilter berdasarkan batas tanggal lokal Asia/Jakarta yang dikonversi ke UTC.

Data awal berisi lima peran, profil dan kontak perusahaan, delapan kategori sparepart dan empat belas jenis layanan. Harga dan durasi masih kosong. Dokumen legal, kredensial, rekening, media serta akun demo belum diisi.

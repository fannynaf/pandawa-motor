# API PANDAWA MOTOR

Backend Spring Boot memakai REST JSON dan sesi bearer berumur 12 jam. Desktop memanggil API melalui koneksi HTTP loopback pada paket Windows. Instalasi LAN harus berada di belakang HTTPS. Semua jadwal dalam antarmuka menggunakan WIB. Database menyimpan waktu transaksi dalam UTC.

| Endpoint | Fungsi |
|---|---|
| GET /actuator/health | Status backend dan MySQL |
| GET /api/auth/state | Cek apakah akun administrator pertama perlu dibuat |
| POST /api/auth/setup | Buat admin pertama menggunakan kunci instalasi, nama pengguna, dan kata sandi |
| POST /api/auth/login | Kirim username dan password, terima sesi dan peran |
| GET /api/auth/me | Periksa nama pengguna dan peran sesi |
| POST /api/auth/logout | Akhiri sesi |
| GET /api/data/{view} | Data sesuai peran. Mendukung q dan page pada daftar utama dan id pada detail baris PO, alamat, dan foto |
| GET /api/company-profile | Profil usaha |
| GET /api/work-orders/{id} | Detail, estimasi, riwayat status, foto |
| GET /api/invoices/{id} | Snapshot tagihan, baris, diskon, dan pembayaran |
| GET /api/reports/summary?from=YYYY-MM-DD&to=YYYY-MM-DD | Rekap keuangan dan metrik operasional |
| GET /api/media/{id} | Foto dengan pemeriksaan hak akses |
| POST /api/actions/{action} | Tindakan domain dengan requestId UUID dan kolom sesuai tindakan |

Kirim header Authorization dengan bearer token untuk endpoint operasional. Permintaan penulisan diikat ke nama tindakan, akun, UUID, dan payload. Pengiriman ulang permintaan yang sama mengembalikan hasil semula. Kunci yang sama dengan data yang berbeda mendapat HTTP 409.

Tindakan utama meliputi `product-save`, `stock-adjust`, `purchase-add`, `purchase-receive`, `checkout`, `payment-add`, `refund`, `booking-add`, `booking-state`, `work-open`, `work-inspect`, `work-estimate`, `work-approval` dan `work-advance`. Lihat spesifikasi formulir di `Views.java` dan permintaan yang diuji di `scripts/check-operations.py`.

Backend menerapkan akses berdasarkan peran dan kepemilikan data. HTTP 400 menandai input yang perlu diperbaiki, 401 sesi atau kredensial yang tidak sah, 403 akses yang tidak tersedia, 404 data yang tidak tersedia, dan 409 konflik transaksi. Respons kesalahan operasional memiliki kolom `message`.

Jalankan `PANDAWA_SMOKE_FLOWS=1 bash scripts/smoke-backend.sh` hanya pada database uji kosong untuk menguji alur lengkap. Skrip membuat akun dan data contoh.

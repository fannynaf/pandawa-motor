# Cadangan dan pemulihan

Pada paket Windows, pilih **Cadangkan database** setelah masuk sebagai Owner atau Super Admin. Aplikasi mengambil snapshot konsisten dengan mysqldump, termasuk transaksi, media dan kredensial yang sudah di-hash. Simpan berkas SQL di penyimpanan yang hanya dapat diakses pengelola.

Untuk pengembangan dengan Docker Compose, jalankan perintah dari root proyek setelah konfigurasi database tersedia.

```bash
docker compose exec -T mysql sh -c 'MYSQL_PWD="$MYSQL_PASSWORD" exec mysqldump --no-tablespaces --set-gtid-purged=OFF --single-transaction --hex-blob --databases "$MYSQL_DATABASE"' > pandawa-backup.sql
```

Uji pemulihan pada instance MySQL 8.4 terpisah dan kosong. Jalankan klien mysql dengan akun administrator dan impor salinan SQL. Pastikan sumber dan tujuan benar sebelum impor. Cocokkan jumlah pelanggan, saldo stok, invoice, media dan hasil login pada salinan. Rencanakan jeda penggunaan sebelum memindahkan konfigurasi backend ke database hasil pemulihan.

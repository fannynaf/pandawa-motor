# PANDAWA MOTOR

Proyek Java desktop untuk e-commerce sparepart mobil dan operasional bengkel PT. Pandawa Motor Kemakmuran. Paket awal berisi backend Spring Boot, klien JavaFX, migrasi MySQL, dan rancangan Fase 1. Klien awal memeriksa status backend dan database.

## Struktur proyek

| Direktori | Isi |
|---|---|
| `pandawa-backend/` | Spring Boot, endpoint status dan migrasi Flyway |
| `pandawa-desktop/` | JavaFX, FXML, CSS dan klien HTTP |
| `database/` | Skrip SQL untuk salinan desain |
| `docs/` | Analisis, profil, use case, ERD dan aturan database |
| `.github/workflows/` | Build Maven dan pemeriksaan backend dengan MySQL |

## Menjalankan starter

Siapkan JDK 21, Maven 3.9+, dan Docker dengan Compose. Salin `.env.example` ke `.env`, lalu isi `DB_PASSWORD` dan `MYSQL_ROOT_PASSWORD` dengan nilai berbeda. Docker membaca `.env` untuk MySQL. Set `DB_PASSWORD` yang sama di lingkungan proses Java, atau masukkan melalui konfigurasi Run IntelliJ IDEA. Nilai dari `.env` tidak otomatis diteruskan ke proses Java.

```bash
docker compose up -d --wait
mvn -B -ntp clean verify
java -jar pandawa-backend/target/pandawa-backend-0.1.0-SNAPSHOT.jar
```

Konfigurasi lokal memakai MySQL di `127.0.0.1:3307` dan API di `127.0.0.1:8080`. Sesuaikan `DB_URL`, `DB_USER`, atau `SERVER_PORT` di lingkungan Java jika nilainya diubah. Buat database kosong `pandawa_motor_db` jika memakai MySQL sendiri.

Verifikasi `curl http://127.0.0.1:8080/actuator/health` menghasilkan `{"status":"UP"}`. Buka terminal kedua dengan Java 21 dan jalankan aplikasi pada desktop grafis.

```bash
mvn -pl pandawa-desktop javafx:run
```

Untuk port API lain, atur `PANDAWA_API_URL`, misalnya `http://127.0.0.1:18080`. Layar **Status koneksi** memeriksa ulang koneksi lewat tombol **Periksa lagi**. Perintah `bash scripts/smoke-backend.sh` dapat dipakai setelah build dengan MySQL hidup dan port backend kosong.

## Dokumen Fase 1

- [Analisis sistem dan arsitektur](docs/SYSTEM_ANALYSIS.md)
- [Profil perusahaan](docs/COMPANY_PROFILE.md)
- [Use case dan diagram aktivitas](docs/USE_CASE.md)
- [ERD konseptual, logis, dan fisik](docs/ERD.md)
- [Rancangan MySQL dan batas transaksi](docs/DATABASE_DESIGN.md)

Status proyek adalah **starter dan Fase 1**. Implementasi login, POS, persediaan, booking, work order, laporan, dan installer mengikuti fase pengembangan berikutnya.

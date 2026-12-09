-- Jalankan hanya sekali setelah database/schema.sql di database salinan desain.
-- Saat menjalankan backend, Flyway menangani data referensi beserta riwayatnya.
SOURCE pandawa-backend/src/main/resources/db/migration/V2__reference_data.sql

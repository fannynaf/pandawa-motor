INSERT INTO roles (code, name) VALUES
    ('SUPER_ADMIN', 'Super Admin'),
    ('OWNER', 'Owner / Admin'),
    ('CASHIER', 'Kasir'),
    ('MECHANIC', 'Mekanik'),
    ('CUSTOMER', 'Pelanggan');

INSERT INTO company_profiles
    (profile_key, legal_name, brand_name, tagline, founder, founded_date, about_description, office_address, city, postal_code)
VALUES
    ('MAIN', 'PT. Pandawa Motor Kemakmuran', 'PANDAWA MOTOR', 'SOLUTION FOR YOUR CAR MAINTENANCE',
     'Dwi Lesmana', '2008-10-05',
     'PANDAWA MOTOR menyediakan pemeliharaan dan perbaikan kendaraan roda empat di Bekasi.',
     'Jl. Raya Kemakmuran No.64, Kel. Marga Jaya, Bekasi Selatan 17141', 'Bekasi', '17141');

INSERT INTO company_contacts (company_id, contact_type, contact_value, display_label, is_public, display_order)
SELECT id, 'PHONE', '+622188953566', '(021) 88953566', TRUE, 1 FROM company_profiles WHERE profile_key = 'MAIN'
UNION ALL
SELECT id, 'WHATSAPP', '+6281280900064', '081280900064', TRUE, 2 FROM company_profiles WHERE profile_key = 'MAIN'
UNION ALL
SELECT id, 'EMAIL', 'pandawamotorkemakmuran64@gmail.com', 'Email', TRUE, 3 FROM company_profiles WHERE profile_key = 'MAIN'
UNION ALL
SELECT id, 'INSTAGRAM', 'pandawa.motor.bekasi', '@pandawa.motor.bekasi', TRUE, 4 FROM company_profiles WHERE profile_key = 'MAIN';

INSERT INTO categories (code, name) VALUES
    ('ACCU', 'Accu'), ('SHOCK-ABSR', 'Shock ABSR'), ('FILTER-OLI', 'Filter Oli'), ('TIEROD', 'Tierod'),
    ('BALL-JOINT', 'Ball Joint'), ('KAMPAS-REM', 'Kampas Rem'), ('FILTER-BENSIN', 'Filter Bensin'), ('BUSI', 'Busi');

INSERT INTO service_categories (code, name) VALUES ('VEHICLE', 'Servis Kendaraan');

INSERT INTO service_packages (category_id, service_code, name, description)
SELECT service_categories.id, seed.code, seed.name, seed.description
FROM service_categories
JOIN (
    SELECT 'SPOORING' AS code, 'Spooring' AS name, CAST(NULL AS CHAR(500)) AS description
    UNION ALL SELECT 'BALANCING', 'Balancing', NULL
    UNION ALL SELECT 'TUNE-UP', 'Tune Up', NULL
    UNION ALL SELECT 'GANTI-OLI', 'Ganti Oli', NULL
    UNION ALL SELECT 'NITROGEN', 'Nitrogen', NULL
    UNION ALL SELECT 'UJI-EMISI', 'Uji Emisi', NULL
    UNION ALL SELECT 'INJECTOR', 'Service Injector', NULL
    UNION ALL SELECT 'FLUSH-MATIC', 'Flushing Oli Matic', NULL
    UNION ALL SELECT 'FLUSH-STEERING', 'Flushing Power Steering', NULL
    UNION ALL SELECT 'FLUSH-REM', 'Flushing Minyak Rem', NULL
    UNION ALL SELECT 'OVERHAUL', 'Overhaul Engine', 'Normalisasi istilah dari profil perusahaan.'
    UNION ALL SELECT 'RACK-STEER', 'Service Rack Steer', NULL
    UNION ALL SELECT 'AC', 'Service AC', NULL
    UNION ALL SELECT 'ELECTRICAL', 'Service Electrical', NULL
) AS seed ON service_categories.code = 'VEHICLE';

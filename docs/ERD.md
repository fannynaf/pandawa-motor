# Entity relationship diagram

## Konseptual

```mermaid
flowchart LR
  Users["Akun dan peran"] --> People["Pelanggan, kendaraan, dan pegawai"]
  Company["Profil perusahaan"] --> Services["Katalog jasa"]
  People --> Booking["Jadwal bengkel"]
  Services --> Booking
  Booking --> Work["Pekerjaan servis"]
  People --> Order["Penjualan dan pesanan"]
  Products["Katalog sparepart"] --> Order
  Products --> Inventory["Persediaan"]
  Procurement["Supplier dan penerimaan barang"] --> Inventory
  Work --> Inventory
  Order --> Inventory
  Work --> Invoice["Tagihan dan pembayaran"]
  Order --> Invoice
  Invoice --> Report["Penerimaan kas, piutang dan laporan"]
  Inventory --> Report
```

## Logis

| Entitas | Relasi dan batas utama |
|---|---|
| Pengguna, peran dan izin | Satu peran memiliki banyak pengguna. Izin dan peran adalah M:N lewat `role_permissions`. |
| Pelanggan, kendaraan dan order | Satu pelanggan memiliki banyak kendaraan dan order, serta paling banyak satu keranjang. POS mendukung pelanggan umum. |
| Produk dan persediaan | Produk dan lokasi adalah M:N melalui saldo persediaan. Satu saldo memiliki banyak mutasi dan reservasi. |
| PO dan penerimaan | Supplier memiliki banyak PO. PO memiliki baris pesanan dan beberapa penerimaan. Setiap penerimaan hanya boleh memuat baris PO yang sama. |
| Booking dan pekerjaan | Booking berisi satu kendaraan, beberapa layanan dan mekanik, serta bay pilihan. Booking dapat menghasilkan satu work order. |
| Work order | Work order dapat mencakup banyak mekanik, layanan, sparepart, media, persetujuan dan peristiwa status. |
| Invoice dan pembayaran | Invoice merujuk tepat satu penjualan atau pekerjaan. Satu invoice menangani beberapa pembayaran parsial dan refund. |
| Profil dan aset | Satu profil memiliki beberapa kontak, dokumen legal, nama referensi klien dan foto. Katalog jasa dikelola terpisah. |

## Fisik

Setiap diagram menampilkan kolom dan foreign key untuk tabel dalam domain. Nama tabel penghubung dari domain lain dapat muncul tanpa atribut. Garis solid menandai foreign key yang menjadi bagian dari primary key. Di sisi induk, satu garis dan lingkaran menunjukkan referensi opsional, dua garis menunjukkan referensi wajib. Indeks, panjang kolom dan check constraint lengkap tercantum pada [migrasi V1](../pandawa-backend/src/main/resources/db/migration/V1__initial_schema.sql).

### Akses, pelanggan dan operasional sistem

```mermaid
erDiagram
    roles {
        bigint id PK
        varchar code UK
        varchar name
    }
    permissions {
        bigint id PK
        varchar code UK
    }
    role_permissions {
        bigint role_id PK,FK
        bigint permission_id PK,FK
    }
    users {
        bigint id PK
        bigint role_id FK
        varchar username UK
        varchar password_hash
        tinyint active
        datetime created_at
        datetime updated_at
    }
    employees {
        bigint id PK
        bigint user_id FK,UK "opsional"
        varchar employee_code UK
        varchar full_name
        varchar specialties "opsional"
        tinyint active
    }
    customers {
        bigint id PK
        bigint user_id FK,UK "opsional"
        varchar customer_code UK
        varchar full_name
        varchar phone "opsional"
        varchar email "opsional"
        tinyint active
        datetime created_at
    }
    customer_addresses {
        bigint id PK
        bigint customer_id FK
        varchar label
        varchar address_text
    }
    vehicles {
        bigint id PK
        bigint customer_id FK
        varchar plate_number UK
        varchar make
        varchar model
        smallint model_year "opsional"
        int odometer_km
        tinyint active
    }
    notifications {
        bigint id PK
        bigint user_id FK
        varchar event_key
        varchar title
        varchar message
        datetime created_at
        datetime read_at "opsional"
    }
    audit_logs {
        bigint id PK
        bigint actor_id FK "opsional"
        varchar action
        varchar entity_type
        bigint entity_id "opsional"
        json details "opsional"
        datetime created_at
    }
    app_settings {
        varchar setting_key PK
        json setting_value
        bigint updated_by FK "opsional"
        datetime updated_at
    }
    users |o..o{ app_settings : "updated_by"
    users |o..o{ audit_logs : "actor_id"
    customers ||..o{ customer_addresses : "customer_id"
    users |o..o| customers : "user_id"
    users |o..o| employees : "user_id"
    users ||..o{ notifications : "user_id"
    roles ||--o{ role_permissions : "role_id"
    permissions ||--o{ role_permissions : "permission_id"
    roles ||..o{ users : "role_id"
    customers ||..o{ vehicles : "customer_id"
```

### Profil perusahaan

```mermaid
erDiagram
    company_profiles {
        bigint id PK
        varchar profile_key UK
        varchar legal_name
        varchar brand_name
        varchar tagline "opsional"
        varchar founder "opsional"
        date founded_date "opsional"
        text about_description "opsional"
        varchar office_address "opsional"
        varchar city "opsional"
        varchar postal_code "opsional"
        varchar logo_key "opsional"
        datetime updated_at
    }
    company_contacts {
        bigint id PK
        bigint company_id FK
        enum contact_type
        varchar contact_value
        varchar display_label
        tinyint is_public
        int display_order
    }
    company_legal_documents {
        bigint id PK
        bigint company_id FK
        varchar document_type
        varchar document_number
        varchar issuer "opsional"
        varchar notes "opsional"
    }
    company_clients {
        bigint id PK
        bigint company_id FK
        varchar client_name
        varchar client_category "opsional"
        varchar logo_key "opsional"
        tinyint logo_authorized
        int display_order
        tinyint active
    }
    company_gallery {
        bigint id PK
        bigint company_id FK
        varchar image_key UK
        varchar title
        varchar description "opsional"
        varchar category "opsional"
        int display_order
        tinyint active
    }
    company_profiles ||..o{ company_clients : "company_id"
    company_profiles ||..o{ company_contacts : "company_id"
    company_profiles ||..o{ company_gallery : "company_id"
    company_profiles ||..o{ company_legal_documents : "company_id"
```

### Katalog, lokasi dan persediaan

```mermaid
erDiagram
    categories {
        bigint id PK
        varchar code UK
        varchar name UK
        tinyint active
    }
    brands {
        bigint id PK
        varchar name UK
        tinyint active
    }
    products {
        bigint id PK
        bigint category_id FK
        bigint brand_id FK "opsional"
        varchar sku UK
        varchar barcode UK "opsional"
        varchar name
        text description "opsional"
        decimal selling_price
        tinyint active
        datetime created_at
        datetime updated_at
    }
    product_images {
        bigint id PK
        bigint product_id FK
        varchar image_key UK
        int display_order
    }
    product_compatibilities {
        bigint id PK
        bigint product_id FK
        varchar make
        varchar model
        smallint year_from
        smallint year_to
    }
    stock_locations {
        bigint id PK
        varchar code UK
        varchar name
        tinyint active
    }
    inventory_balances {
        bigint product_id PK,FK
        bigint location_id PK,FK
        int stock_qty
        int reserved_qty
        int minimum_qty
        decimal average_unit_cost
        datetime updated_at
    }
    stock_reservations {
        bigint order_item_id PK,FK
        bigint product_id FK
        bigint location_id PK,FK
        int quantity
        enum status
        datetime expires_at
    }
    stock_movements {
        bigint id PK
        bigint product_id FK
        bigint location_id FK
        bigint actor_id FK
        bigint receipt_item_id FK "opsional"
        bigint order_item_id FK "opsional"
        bigint work_order_item_id FK "opsional"
        bigint reversal_of_id FK "opsional"
        char transfer_key "opsional"
        varchar event_key UK
        enum reason
        int quantity_delta
        decimal unit_cost
        varchar notes "opsional"
        datetime created_at
    }
    products ||--o{ inventory_balances : "product_id"
    stock_locations ||--o{ inventory_balances : "location_id"
    products ||..o{ product_compatibilities : "product_id"
    products ||..o{ product_images : "product_id"
    categories ||..o{ products : "category_id"
    brands |o..o{ products : "brand_id"
    inventory_balances ||..o{ stock_movements : "product_id"
    users ||..o{ stock_movements : "actor_id"
    purchase_receipt_items |o..o{ stock_movements : "receipt_item_id"
    order_items |o..o{ stock_movements : "order_item_id"
    work_order_items |o..o{ stock_movements : "work_order_item_id"
    stock_movements |o..o{ stock_movements : "reversal_of_id"
    order_items ||..o{ stock_reservations : "order_item_id"
    inventory_balances ||..o{ stock_reservations : "product_id"
```

### Supplier dan pembelian

```mermaid
erDiagram
    suppliers {
        bigint id PK
        varchar supplier_code UK
        varchar name
        varchar contact_name "opsional"
        varchar phone "opsional"
        varchar email "opsional"
        varchar address_text "opsional"
        tinyint active
    }
    purchases {
        bigint id PK
        bigint supplier_id FK
        bigint created_by FK
        varchar purchase_number UK
        enum status
        datetime created_at
    }
    purchase_items {
        bigint id PK
        bigint purchase_id FK
        bigint product_id FK
        int ordered_qty
        decimal unit_cost
    }
    purchase_receipts {
        bigint id PK
        bigint purchase_id FK
        bigint received_by FK
        char request_id UK
        datetime received_at
    }
    purchase_receipt_items {
        bigint id PK
        bigint purchase_id FK
        bigint receipt_id FK
        bigint purchase_item_id FK
        bigint location_id FK
        int received_qty
    }
    purchases ||..o{ purchase_items : "purchase_id"
    products ||..o{ purchase_items : "product_id"
    purchase_receipts ||..o{ purchase_receipt_items : "receipt_id"
    purchase_items ||..o{ purchase_receipt_items : "purchase_item_id"
    stock_locations ||..o{ purchase_receipt_items : "location_id"
    purchases ||..o{ purchase_receipts : "purchase_id"
    users ||..o{ purchase_receipts : "received_by"
    suppliers ||..o{ purchases : "supplier_id"
    users ||..o{ purchases : "created_by"
```

### Pesanan, pembayaran dan kas

```mermaid
erDiagram
    carts {
        bigint id PK
        bigint customer_id FK,UK
        datetime updated_at
    }
    cart_items {
        bigint cart_id PK,FK
        bigint product_id PK,FK
        int quantity
    }
    vouchers {
        bigint id PK
        varchar code UK
        enum discount_type
        decimal discount_value
        int quota "opsional"
        datetime starts_at
        datetime ends_at
        tinyint active
    }
    orders {
        bigint id PK
        bigint customer_id FK "opsional"
        bigint created_by FK
        varchar order_number UK
        char request_id UK
        enum channel
        enum status
        varchar fulfillment_address "opsional"
        decimal subtotal
        decimal discount
        decimal total "opsional"
        datetime created_at
    }
    order_items {
        bigint id PK
        bigint order_id FK
        bigint product_id FK
        varchar sku_snapshot
        varchar name_snapshot
        int quantity
        decimal unit_price
        decimal line_total "opsional"
    }
    voucher_usages {
        bigint order_id PK,FK
        bigint voucher_id FK
        decimal discount_amount
        datetime redeemed_at
    }
    product_reviews {
        bigint id PK
        bigint order_item_id FK,UK
        tinyint rating
        varchar comment "opsional"
        datetime created_at
    }
    invoices {
        bigint id PK
        bigint order_id FK,UK "opsional"
        bigint work_order_id FK,UK "opsional"
        varchar invoice_number UK
        enum status
        decimal total
        json billing_snapshot
        datetime issued_at
    }
    payments {
        bigint id PK
        bigint invoice_id FK
        bigint cash_session_id FK "opsional"
        bigint recorded_by FK
        bigint refund_of_id FK "opsional"
        char request_id UK
        enum method
        decimal amount
        decimal tendered_cash "opsional"
        varchar external_reference "opsional"
        datetime received_at
    }
    cash_sessions {
        bigint id PK
        bigint cashier_id FK
        datetime opened_at
        datetime closed_at "opsional"
        decimal opening_cash
        decimal counted_cash "opsional"
        bigint open_cashier_id UK "opsional"
    }
    cash_movements {
        bigint id PK
        bigint session_id FK
        bigint expense_id FK,UK "opsional"
        bigint recorded_by FK
        enum direction
        decimal amount
        varchar reason
        datetime created_at
    }
    expenses {
        bigint id PK
        bigint recorded_by FK
        varchar category
        varchar description
        decimal amount
        datetime occurred_at
        datetime voided_at "opsional"
    }
    carts ||--o{ cart_items : "cart_id"
    products ||--o{ cart_items : "product_id"
    customers ||..o| carts : "customer_id"
    cash_sessions ||..o{ cash_movements : "session_id"
    expenses |o..o| cash_movements : "expense_id"
    users ||..o{ cash_movements : "recorded_by"
    users ||..o{ cash_sessions : "cashier_id"
    users ||..o{ expenses : "recorded_by"
    orders |o..o| invoices : "order_id"
    work_orders |o..o| invoices : "work_order_id"
    orders ||..o{ order_items : "order_id"
    products ||..o{ order_items : "product_id"
    customers |o..o{ orders : "customer_id"
    users ||..o{ orders : "created_by"
    invoices ||..o{ payments : "invoice_id"
    cash_sessions |o..o{ payments : "cash_session_id"
    users ||..o{ payments : "recorded_by"
    payments |o..o{ payments : "refund_of_id"
    order_items ||..o| product_reviews : "order_item_id"
    orders ||--o| voucher_usages : "order_id"
    vouchers ||..o{ voucher_usages : "voucher_id"
```

### Servis, alokasi dan work order

```mermaid
erDiagram
    service_categories {
        bigint id PK
        varchar code UK
        varchar name UK
    }
    service_packages {
        bigint id PK
        bigint category_id FK
        varchar service_code UK
        varchar name UK
        varchar description "opsional"
        decimal base_price "opsional"
        int duration_minutes "opsional"
        int required_mechanics
        tinyint active
    }
    service_parts {
        bigint service_id PK,FK
        bigint product_id PK,FK
        int suggested_qty
    }
    workshop_bays {
        bigint id PK
        varchar code UK
        varchar name
        tinyint active
    }
    mechanic_schedules {
        bigint id PK
        bigint employee_id FK
        datetime starts_at
        datetime ends_at
    }
    bookings {
        bigint id PK
        bigint customer_id FK
        bigint vehicle_id FK
        bigint bay_id FK "opsional"
        bigint created_by FK
        varchar booking_number UK
        char request_id UK
        datetime starts_at
        datetime ends_at
        varchar complaint
        decimal estimated_cost "opsional"
        enum status
        datetime created_at
    }
    booking_services {
        bigint booking_id PK,FK
        bigint service_id PK,FK
    }
    booking_mechanics {
        bigint booking_id PK,FK
        bigint employee_id PK,FK
    }
    work_orders {
        bigint id PK
        bigint booking_id FK,UK "opsional"
        bigint customer_id FK
        bigint vehicle_id FK
        bigint opened_by FK
        varchar work_order_number UK
        enum status
        int odometer_km
        varchar complaint
        text intake_notes "opsional"
        text diagnosis "opsional"
        text quality_notes "opsional"
        datetime created_at
        datetime completed_at "opsional"
    }
    work_order_mechanics {
        bigint work_order_id PK,FK
        bigint employee_id PK,FK
        datetime assigned_at
    }
    work_order_items {
        bigint id PK
        bigint work_order_id FK
        bigint product_id FK "opsional"
        bigint service_id FK "opsional"
        varchar description_snapshot
        int quantity
        decimal unit_price
    }
    work_order_approvals {
        bigint id PK
        bigint work_order_id FK
        int estimate_version
        decimal estimate_total
        json estimate_lines
        enum decision
        datetime decision_at "opsional"
        bigint recorded_by FK
        varchar notes "opsional"
    }
    work_order_media {
        bigint id PK
        bigint work_order_id FK
        varchar media_key UK
        varchar caption "opsional"
        datetime created_at
    }
    work_order_status_history {
        bigint id PK
        bigint work_order_id FK
        bigint changed_by FK
        varchar previous_status "opsional"
        varchar status
        varchar notes "opsional"
        datetime changed_at
    }
    bookings ||--o{ booking_mechanics : "booking_id"
    employees ||--o{ booking_mechanics : "employee_id"
    bookings ||--o{ booking_services : "booking_id"
    service_packages ||--o{ booking_services : "service_id"
    vehicles ||..o{ bookings : "vehicle_id"
    customers ||..o{ bookings : "customer_id"
    workshop_bays |o..o{ bookings : "bay_id"
    users ||..o{ bookings : "created_by"
    employees ||..o{ mechanic_schedules : "employee_id"
    service_categories ||..o{ service_packages : "category_id"
    service_packages ||--o{ service_parts : "service_id"
    products ||--o{ service_parts : "product_id"
    work_orders ||..o{ work_order_approvals : "work_order_id"
    users ||..o{ work_order_approvals : "recorded_by"
    work_orders ||..o{ work_order_items : "work_order_id"
    products |o..o{ work_order_items : "product_id"
    service_packages |o..o{ work_order_items : "service_id"
    work_orders ||--o{ work_order_mechanics : "work_order_id"
    employees ||--o{ work_order_mechanics : "employee_id"
    work_orders ||..o{ work_order_media : "work_order_id"
    work_orders ||..o{ work_order_status_history : "work_order_id"
    users ||..o{ work_order_status_history : "changed_by"
    bookings |o..o| work_orders : "booking_id"
    vehicles ||..o{ work_orders : "vehicle_id"
    customers ||..o{ work_orders : "customer_id"
    users ||..o{ work_orders : "opened_by"
```

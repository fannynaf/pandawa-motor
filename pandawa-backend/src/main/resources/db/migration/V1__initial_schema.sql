CREATE TABLE roles (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    code VARCHAR(40) NOT NULL UNIQUE,
    name VARCHAR(80) NOT NULL
);

CREATE TABLE permissions (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    code VARCHAR(80) NOT NULL UNIQUE
);

CREATE TABLE role_permissions (
    role_id BIGINT NOT NULL,
    permission_id BIGINT NOT NULL,
    PRIMARY KEY (role_id, permission_id),
    FOREIGN KEY (role_id) REFERENCES roles (id),
    FOREIGN KEY (permission_id) REFERENCES permissions (id)
);

CREATE TABLE users (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    role_id BIGINT NOT NULL,
    username VARCHAR(80) NOT NULL UNIQUE,
    password_hash VARCHAR(100) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    FOREIGN KEY (role_id) REFERENCES roles (id)
);

CREATE TABLE employees (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT UNIQUE,
    employee_code VARCHAR(32) NOT NULL UNIQUE,
    full_name VARCHAR(150) NOT NULL,
    specialties VARCHAR(255),
    active BOOLEAN NOT NULL DEFAULT TRUE,
    FOREIGN KEY (user_id) REFERENCES users (id)
);

CREATE TABLE customers (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT UNIQUE,
    customer_code VARCHAR(32) NOT NULL UNIQUE,
    full_name VARCHAR(150) NOT NULL,
    phone VARCHAR(32),
    email VARCHAR(254),
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    FOREIGN KEY (user_id) REFERENCES users (id)
);

CREATE TABLE customer_addresses (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    customer_id BIGINT NOT NULL,
    label VARCHAR(50) NOT NULL,
    address_text VARCHAR(500) NOT NULL,
    FOREIGN KEY (customer_id) REFERENCES customers (id)
);

CREATE TABLE vehicles (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    customer_id BIGINT NOT NULL,
    plate_number VARCHAR(20) NOT NULL UNIQUE,
    make VARCHAR(80) NOT NULL,
    model VARCHAR(80) NOT NULL,
    model_year SMALLINT UNSIGNED,
    odometer_km INT UNSIGNED NOT NULL DEFAULT 0,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    UNIQUE (id, customer_id),
    FOREIGN KEY (customer_id) REFERENCES customers (id)
);

CREATE TABLE company_profiles (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    profile_key VARCHAR(24) NOT NULL UNIQUE,
    legal_name VARCHAR(180) NOT NULL,
    brand_name VARCHAR(120) NOT NULL,
    tagline VARCHAR(200),
    founder VARCHAR(150),
    founded_date DATE,
    about_description TEXT,
    office_address VARCHAR(255),
    city VARCHAR(100),
    postal_code VARCHAR(16),
    logo_key VARCHAR(255),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6)
);

CREATE TABLE company_contacts (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    company_id BIGINT NOT NULL,
    contact_type ENUM('PHONE','WHATSAPP','EMAIL','INSTAGRAM') NOT NULL,
    contact_value VARCHAR(254) NOT NULL,
    display_label VARCHAR(100) NOT NULL,
    is_public BOOLEAN NOT NULL DEFAULT FALSE,
    display_order INT UNSIGNED NOT NULL DEFAULT 0,
    UNIQUE (company_id, contact_type, contact_value),
    FOREIGN KEY (company_id) REFERENCES company_profiles (id)
);

CREATE TABLE company_legal_documents (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    company_id BIGINT NOT NULL,
    document_type VARCHAR(80) NOT NULL,
    document_number VARCHAR(120) NOT NULL,
    issuer VARCHAR(150),
    notes VARCHAR(500),
    UNIQUE (company_id, document_type, document_number),
    FOREIGN KEY (company_id) REFERENCES company_profiles (id)
);

CREATE TABLE company_clients (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    company_id BIGINT NOT NULL,
    client_name VARCHAR(180) NOT NULL,
    client_category VARCHAR(80),
    logo_key VARCHAR(255),
    logo_authorized BOOLEAN NOT NULL DEFAULT FALSE,
    display_order INT UNSIGNED NOT NULL DEFAULT 0,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    UNIQUE (company_id, client_name),
    FOREIGN KEY (company_id) REFERENCES company_profiles (id)
);

CREATE TABLE company_gallery (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    company_id BIGINT NOT NULL,
    image_key VARCHAR(255) NOT NULL UNIQUE,
    title VARCHAR(150) NOT NULL,
    description VARCHAR(500),
    category VARCHAR(80),
    display_order INT UNSIGNED NOT NULL DEFAULT 0,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    FOREIGN KEY (company_id) REFERENCES company_profiles (id)
);

CREATE TABLE categories (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    code VARCHAR(40) NOT NULL UNIQUE,
    name VARCHAR(100) NOT NULL UNIQUE,
    active BOOLEAN NOT NULL DEFAULT TRUE
);

CREATE TABLE brands (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(100) NOT NULL UNIQUE,
    active BOOLEAN NOT NULL DEFAULT TRUE
);

CREATE TABLE products (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    category_id BIGINT NOT NULL,
    brand_id BIGINT,
    sku VARCHAR(64) NOT NULL UNIQUE,
    barcode VARCHAR(64) UNIQUE,
    name VARCHAR(150) NOT NULL,
    description TEXT,
    selling_price DECIMAL(15,2) NOT NULL CHECK (selling_price >= 0),
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    INDEX ix_products_catalog (category_id, active, selling_price, id),
    FOREIGN KEY (category_id) REFERENCES categories (id),
    FOREIGN KEY (brand_id) REFERENCES brands (id)
);

CREATE TABLE product_images (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    product_id BIGINT NOT NULL,
    image_key VARCHAR(255) NOT NULL UNIQUE,
    display_order INT UNSIGNED NOT NULL DEFAULT 0,
    FOREIGN KEY (product_id) REFERENCES products (id)
);

CREATE TABLE product_compatibilities (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    product_id BIGINT NOT NULL,
    make VARCHAR(80) NOT NULL,
    model VARCHAR(80) NOT NULL,
    year_from SMALLINT UNSIGNED NOT NULL,
    year_to SMALLINT UNSIGNED NOT NULL,
    UNIQUE (product_id, make, model, year_from, year_to),
    CHECK (year_to >= year_from),
    FOREIGN KEY (product_id) REFERENCES products (id)
);

CREATE TABLE stock_locations (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    code VARCHAR(32) NOT NULL UNIQUE,
    name VARCHAR(100) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE
);

CREATE TABLE inventory_balances (
    product_id BIGINT NOT NULL,
    location_id BIGINT NOT NULL,
    stock_qty INT NOT NULL DEFAULT 0,
    reserved_qty INT NOT NULL DEFAULT 0,
    minimum_qty INT UNSIGNED NOT NULL DEFAULT 0,
    average_unit_cost DECIMAL(15,2) NOT NULL DEFAULT 0 CHECK (average_unit_cost >= 0),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (product_id, location_id),
    CHECK (stock_qty >= 0 AND reserved_qty >= 0 AND stock_qty >= reserved_qty),
    FOREIGN KEY (product_id) REFERENCES products (id),
    FOREIGN KEY (location_id) REFERENCES stock_locations (id)
);

CREATE TABLE suppliers (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    supplier_code VARCHAR(32) NOT NULL UNIQUE,
    name VARCHAR(150) NOT NULL,
    contact_name VARCHAR(150),
    phone VARCHAR(32),
    email VARCHAR(254),
    address_text VARCHAR(500),
    active BOOLEAN NOT NULL DEFAULT TRUE
);

CREATE TABLE purchases (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    supplier_id BIGINT NOT NULL,
    created_by BIGINT NOT NULL,
    purchase_number VARCHAR(36) NOT NULL UNIQUE,
    status ENUM('DRAFT','ORDERED','PARTIALLY_RECEIVED','RECEIVED','CANCELLED') NOT NULL DEFAULT 'DRAFT',
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    FOREIGN KEY (supplier_id) REFERENCES suppliers (id),
    FOREIGN KEY (created_by) REFERENCES users (id)
);

CREATE TABLE purchase_items (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    purchase_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    ordered_qty INT NOT NULL CHECK (ordered_qty > 0),
    unit_cost DECIMAL(15,2) NOT NULL CHECK (unit_cost >= 0),
    UNIQUE (purchase_id, product_id),
    UNIQUE (id, purchase_id),
    FOREIGN KEY (purchase_id) REFERENCES purchases (id),
    FOREIGN KEY (product_id) REFERENCES products (id)
);

CREATE TABLE purchase_receipts (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    purchase_id BIGINT NOT NULL,
    received_by BIGINT NOT NULL,
    request_id CHAR(36) NOT NULL UNIQUE,
    received_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    UNIQUE (id, purchase_id),
    FOREIGN KEY (purchase_id) REFERENCES purchases (id),
    FOREIGN KEY (received_by) REFERENCES users (id)
);

CREATE TABLE purchase_receipt_items (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    purchase_id BIGINT NOT NULL,
    receipt_id BIGINT NOT NULL,
    purchase_item_id BIGINT NOT NULL,
    location_id BIGINT NOT NULL,
    received_qty INT NOT NULL CHECK (received_qty > 0),
    UNIQUE (receipt_id, purchase_item_id, location_id),
    FOREIGN KEY (receipt_id, purchase_id) REFERENCES purchase_receipts (id, purchase_id),
    FOREIGN KEY (purchase_item_id, purchase_id) REFERENCES purchase_items (id, purchase_id),
    FOREIGN KEY (location_id) REFERENCES stock_locations (id)
);

CREATE TABLE cash_sessions (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    cashier_id BIGINT NOT NULL,
    opened_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    closed_at DATETIME(6),
    opening_cash DECIMAL(15,2) NOT NULL CHECK (opening_cash >= 0),
    counted_cash DECIMAL(15,2) CHECK (counted_cash >= 0),
    open_cashier_id BIGINT GENERATED ALWAYS AS (IF(closed_at IS NULL, cashier_id, NULL)) STORED,
    UNIQUE (open_cashier_id),
    CHECK ((closed_at IS NULL AND counted_cash IS NULL)
        OR (closed_at IS NOT NULL AND counted_cash IS NOT NULL AND closed_at >= opened_at)),
    FOREIGN KEY (cashier_id) REFERENCES users (id)
);

CREATE TABLE carts (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    customer_id BIGINT NOT NULL UNIQUE,
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    FOREIGN KEY (customer_id) REFERENCES customers (id)
);

CREATE TABLE cart_items (
    cart_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    quantity INT NOT NULL CHECK (quantity > 0),
    PRIMARY KEY (cart_id, product_id),
    FOREIGN KEY (cart_id) REFERENCES carts (id),
    FOREIGN KEY (product_id) REFERENCES products (id)
);

CREATE TABLE vouchers (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    code VARCHAR(40) NOT NULL UNIQUE,
    discount_type ENUM('FIXED','PERCENT') NOT NULL,
    discount_value DECIMAL(15,2) NOT NULL CHECK (discount_value > 0),
    quota INT UNSIGNED,
    starts_at DATETIME(6) NOT NULL,
    ends_at DATETIME(6) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    CHECK (ends_at > starts_at),
    CHECK (discount_type <> 'PERCENT' OR discount_value <= 100)
);

CREATE TABLE orders (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    customer_id BIGINT,
    created_by BIGINT NOT NULL,
    order_number VARCHAR(36) NOT NULL UNIQUE,
    request_id CHAR(36) NOT NULL UNIQUE,
    channel ENUM('POS','SELF_SERVICE') NOT NULL,
    status ENUM('PENDING','CONFIRMED','FULFILLED','CANCELLED') NOT NULL DEFAULT 'PENDING',
    fulfillment_address VARCHAR(500),
    subtotal DECIMAL(15,2) NOT NULL CHECK (subtotal >= 0),
    discount DECIMAL(15,2) NOT NULL DEFAULT 0 CHECK (discount >= 0),
    total DECIMAL(15,2) GENERATED ALWAYS AS (subtotal - discount) STORED,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CHECK (discount <= subtotal),
    CHECK (channel = 'POS' OR customer_id IS NOT NULL),
    INDEX ix_orders_customer_date (customer_id, created_at, id),
    FOREIGN KEY (customer_id) REFERENCES customers (id),
    FOREIGN KEY (created_by) REFERENCES users (id)
);

CREATE TABLE order_items (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    order_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    sku_snapshot VARCHAR(64) NOT NULL,
    name_snapshot VARCHAR(150) NOT NULL,
    quantity INT NOT NULL CHECK (quantity > 0),
    unit_price DECIMAL(15,2) NOT NULL CHECK (unit_price >= 0),
    line_total DECIMAL(15,2) GENERATED ALWAYS AS (quantity * unit_price) STORED,
    UNIQUE (order_id, product_id),
    UNIQUE (id, product_id),
    FOREIGN KEY (order_id) REFERENCES orders (id),
    FOREIGN KEY (product_id) REFERENCES products (id)
);

CREATE TABLE stock_reservations (
    order_item_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    location_id BIGINT NOT NULL,
    quantity INT NOT NULL CHECK (quantity > 0),
    status ENUM('ACTIVE','CONSUMED','RELEASED') NOT NULL DEFAULT 'ACTIVE',
    expires_at DATETIME(6) NOT NULL,
    PRIMARY KEY (order_item_id, location_id),
    INDEX ix_reservations_expiry (status, expires_at),
    FOREIGN KEY (order_item_id, product_id) REFERENCES order_items (id, product_id),
    FOREIGN KEY (product_id, location_id) REFERENCES inventory_balances (product_id, location_id)
);

CREATE TABLE voucher_usages (
    order_id BIGINT PRIMARY KEY,
    voucher_id BIGINT NOT NULL,
    discount_amount DECIMAL(15,2) NOT NULL CHECK (discount_amount > 0),
    redeemed_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    FOREIGN KEY (order_id) REFERENCES orders (id),
    FOREIGN KEY (voucher_id) REFERENCES vouchers (id)
);

CREATE TABLE product_reviews (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    order_item_id BIGINT NOT NULL UNIQUE,
    rating TINYINT NOT NULL CHECK (rating BETWEEN 1 AND 5),
    comment VARCHAR(2000),
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    FOREIGN KEY (order_item_id) REFERENCES order_items (id)
);

CREATE TABLE service_categories (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    code VARCHAR(40) NOT NULL UNIQUE,
    name VARCHAR(100) NOT NULL UNIQUE
);

CREATE TABLE service_packages (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    category_id BIGINT NOT NULL,
    service_code VARCHAR(40) NOT NULL UNIQUE,
    name VARCHAR(150) NOT NULL UNIQUE,
    description VARCHAR(500),
    base_price DECIMAL(15,2) CHECK (base_price >= 0),
    duration_minutes INT CHECK (duration_minutes > 0),
    required_mechanics INT NOT NULL DEFAULT 1 CHECK (required_mechanics > 0),
    active BOOLEAN NOT NULL DEFAULT TRUE,
    FOREIGN KEY (category_id) REFERENCES service_categories (id)
);

CREATE TABLE service_parts (
    service_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    suggested_qty INT NOT NULL CHECK (suggested_qty > 0),
    PRIMARY KEY (service_id, product_id),
    FOREIGN KEY (service_id) REFERENCES service_packages (id),
    FOREIGN KEY (product_id) REFERENCES products (id)
);

CREATE TABLE workshop_bays (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    code VARCHAR(32) NOT NULL UNIQUE,
    name VARCHAR(100) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE
);

CREATE TABLE mechanic_schedules (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    employee_id BIGINT NOT NULL,
    starts_at DATETIME(6) NOT NULL,
    ends_at DATETIME(6) NOT NULL,
    CHECK (ends_at > starts_at),
    UNIQUE (employee_id, starts_at),
    FOREIGN KEY (employee_id) REFERENCES employees (id)
);

CREATE TABLE bookings (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    customer_id BIGINT NOT NULL,
    vehicle_id BIGINT NOT NULL,
    bay_id BIGINT,
    created_by BIGINT NOT NULL,
    booking_number VARCHAR(36) NOT NULL UNIQUE,
    request_id CHAR(36) NOT NULL UNIQUE,
    starts_at DATETIME(6) NOT NULL,
    ends_at DATETIME(6) NOT NULL,
    complaint VARCHAR(1200) NOT NULL,
    estimated_cost DECIMAL(15,2) CHECK (estimated_cost >= 0),
    status ENUM('PENDING','CONFIRMED','CHECKED_IN','CANCELLED','NO_SHOW','COMPLETED') NOT NULL DEFAULT 'PENDING',
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    UNIQUE (id, customer_id, vehicle_id),
    CHECK (ends_at > starts_at),
    INDEX ix_booking_bay_window (bay_id, status, starts_at, ends_at),
    INDEX ix_booking_vehicle_window (vehicle_id, status, starts_at, ends_at),
    FOREIGN KEY (vehicle_id, customer_id) REFERENCES vehicles (id, customer_id),
    FOREIGN KEY (customer_id) REFERENCES customers (id),
    FOREIGN KEY (bay_id) REFERENCES workshop_bays (id),
    FOREIGN KEY (created_by) REFERENCES users (id)
);

CREATE TABLE booking_services (
    booking_id BIGINT NOT NULL,
    service_id BIGINT NOT NULL,
    PRIMARY KEY (booking_id, service_id),
    FOREIGN KEY (booking_id) REFERENCES bookings (id),
    FOREIGN KEY (service_id) REFERENCES service_packages (id)
);

CREATE TABLE booking_mechanics (
    booking_id BIGINT NOT NULL,
    employee_id BIGINT NOT NULL,
    PRIMARY KEY (booking_id, employee_id),
    INDEX ix_booking_mechanic (employee_id, booking_id),
    FOREIGN KEY (booking_id) REFERENCES bookings (id),
    FOREIGN KEY (employee_id) REFERENCES employees (id)
);

CREATE TABLE work_orders (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    booking_id BIGINT UNIQUE,
    customer_id BIGINT NOT NULL,
    vehicle_id BIGINT NOT NULL,
    opened_by BIGINT NOT NULL,
    work_order_number VARCHAR(36) NOT NULL UNIQUE,
    status ENUM('OPEN','INSPECTION','WAITING_APPROVAL','APPROVED','IN_PROGRESS','WAITING_PARTS','QUALITY_CHECK','COMPLETED','CANCELLED') NOT NULL DEFAULT 'OPEN',
    odometer_km INT UNSIGNED NOT NULL,
    complaint VARCHAR(1200) NOT NULL,
    intake_notes TEXT,
    diagnosis TEXT,
    quality_notes TEXT,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    completed_at DATETIME(6),
    INDEX ix_work_order_vehicle_date (vehicle_id, created_at, id),
    INDEX ix_work_order_status_date (status, created_at),
    FOREIGN KEY (booking_id, customer_id, vehicle_id) REFERENCES bookings (id, customer_id, vehicle_id),
    FOREIGN KEY (vehicle_id, customer_id) REFERENCES vehicles (id, customer_id),
    FOREIGN KEY (customer_id) REFERENCES customers (id),
    FOREIGN KEY (opened_by) REFERENCES users (id)
);

CREATE TABLE work_order_mechanics (
    work_order_id BIGINT NOT NULL,
    employee_id BIGINT NOT NULL,
    assigned_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (work_order_id, employee_id),
    FOREIGN KEY (work_order_id) REFERENCES work_orders (id),
    FOREIGN KEY (employee_id) REFERENCES employees (id)
);

CREATE TABLE work_order_items (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    work_order_id BIGINT NOT NULL,
    product_id BIGINT,
    service_id BIGINT,
    description_snapshot VARCHAR(180) NOT NULL,
    quantity INT NOT NULL CHECK (quantity > 0),
    unit_price DECIMAL(15,2) NOT NULL CHECK (unit_price >= 0),
    CHECK ((product_id IS NULL) <> (service_id IS NULL)),
    FOREIGN KEY (work_order_id) REFERENCES work_orders (id),
    FOREIGN KEY (product_id) REFERENCES products (id),
    FOREIGN KEY (service_id) REFERENCES service_packages (id)
);

CREATE TABLE work_order_approvals (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    work_order_id BIGINT NOT NULL,
    estimate_version INT NOT NULL CHECK (estimate_version > 0),
    estimate_total DECIMAL(15,2) NOT NULL CHECK (estimate_total >= 0),
    estimate_lines JSON NOT NULL,
    decision ENUM('PENDING','APPROVED','DECLINED') NOT NULL DEFAULT 'PENDING',
    decision_at DATETIME(6),
    recorded_by BIGINT NOT NULL,
    notes VARCHAR(800),
    UNIQUE (work_order_id, estimate_version),
    CHECK ((decision = 'PENDING' AND decision_at IS NULL) OR (decision <> 'PENDING' AND decision_at IS NOT NULL)),
    FOREIGN KEY (work_order_id) REFERENCES work_orders (id),
    FOREIGN KEY (recorded_by) REFERENCES users (id)
);

CREATE TABLE work_order_media (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    work_order_id BIGINT NOT NULL,
    media_key VARCHAR(255) NOT NULL UNIQUE,
    caption VARCHAR(255),
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    FOREIGN KEY (work_order_id) REFERENCES work_orders (id)
);

CREATE TABLE work_order_status_history (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    work_order_id BIGINT NOT NULL,
    changed_by BIGINT NOT NULL,
    previous_status VARCHAR(32),
    status VARCHAR(32) NOT NULL,
    notes VARCHAR(800),
    changed_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    INDEX ix_work_order_history (work_order_id, changed_at, id),
    FOREIGN KEY (work_order_id) REFERENCES work_orders (id),
    FOREIGN KEY (changed_by) REFERENCES users (id)
);

CREATE TABLE stock_movements (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    product_id BIGINT NOT NULL,
    location_id BIGINT NOT NULL,
    actor_id BIGINT NOT NULL,
    receipt_item_id BIGINT,
    order_item_id BIGINT,
    work_order_item_id BIGINT,
    reversal_of_id BIGINT,
    transfer_key CHAR(36),
    event_key VARCHAR(100) NOT NULL UNIQUE,
    reason ENUM('RECEIVING','SALE','WORK_ORDER','RETURN','ADJUSTMENT','TRANSFER_IN','TRANSFER_OUT') NOT NULL,
    quantity_delta INT NOT NULL CHECK (quantity_delta <> 0),
    unit_cost DECIMAL(15,2) NOT NULL CHECK (unit_cost >= 0),
    notes VARCHAR(500),
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CHECK ((receipt_item_id IS NOT NULL) + (order_item_id IS NOT NULL) + (work_order_item_id IS NOT NULL) <= 1),
    INDEX ix_movements_history (product_id, location_id, created_at, id),
    FOREIGN KEY (product_id, location_id) REFERENCES inventory_balances (product_id, location_id),
    FOREIGN KEY (actor_id) REFERENCES users (id),
    FOREIGN KEY (receipt_item_id) REFERENCES purchase_receipt_items (id),
    FOREIGN KEY (order_item_id, product_id) REFERENCES order_items (id, product_id),
    FOREIGN KEY (work_order_item_id) REFERENCES work_order_items (id),
    FOREIGN KEY (reversal_of_id) REFERENCES stock_movements (id)
);

CREATE TABLE invoices (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    order_id BIGINT UNIQUE,
    work_order_id BIGINT UNIQUE,
    invoice_number VARCHAR(36) NOT NULL UNIQUE,
    status ENUM('ISSUED','VOID') NOT NULL DEFAULT 'ISSUED',
    total DECIMAL(15,2) NOT NULL CHECK (total >= 0),
    billing_snapshot JSON NOT NULL,
    issued_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CHECK ((order_id IS NULL) <> (work_order_id IS NULL)),
    INDEX ix_invoices_reports (status, issued_at, id),
    FOREIGN KEY (order_id) REFERENCES orders (id),
    FOREIGN KEY (work_order_id) REFERENCES work_orders (id)
);

CREATE TABLE payments (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    invoice_id BIGINT NOT NULL,
    cash_session_id BIGINT,
    recorded_by BIGINT NOT NULL,
    refund_of_id BIGINT,
    request_id CHAR(36) NOT NULL UNIQUE,
    method ENUM('CASH','TRANSFER','QRIS_DEMO') NOT NULL,
    amount DECIMAL(15,2) NOT NULL CHECK (amount > 0),
    tendered_cash DECIMAL(15,2),
    external_reference VARCHAR(120),
    received_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    UNIQUE (id, invoice_id),
    UNIQUE (method, external_reference),
    INDEX ix_payments_invoice_date (invoice_id, received_at, id),
    CHECK ((method = 'CASH' AND cash_session_id IS NOT NULL) OR (method <> 'CASH' AND cash_session_id IS NULL)),
    CHECK ((method = 'CASH' AND refund_of_id IS NULL AND tendered_cash IS NOT NULL AND tendered_cash >= amount)
        OR ((method <> 'CASH' OR refund_of_id IS NOT NULL) AND tendered_cash IS NULL)),
    FOREIGN KEY (invoice_id) REFERENCES invoices (id),
    FOREIGN KEY (cash_session_id) REFERENCES cash_sessions (id),
    FOREIGN KEY (recorded_by) REFERENCES users (id),
    FOREIGN KEY (refund_of_id, invoice_id) REFERENCES payments (id, invoice_id)
);

CREATE TABLE expenses (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    recorded_by BIGINT NOT NULL,
    category VARCHAR(80) NOT NULL,
    description VARCHAR(500) NOT NULL,
    amount DECIMAL(15,2) NOT NULL CHECK (amount > 0),
    occurred_at DATETIME(6) NOT NULL,
    voided_at DATETIME(6),
    INDEX ix_expenses_date (occurred_at, id),
    FOREIGN KEY (recorded_by) REFERENCES users (id)
);

CREATE TABLE cash_movements (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    session_id BIGINT NOT NULL,
    expense_id BIGINT UNIQUE,
    recorded_by BIGINT NOT NULL,
    direction ENUM('IN','OUT') NOT NULL,
    amount DECIMAL(15,2) NOT NULL CHECK (amount > 0),
    reason VARCHAR(255) NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CHECK (expense_id IS NULL OR direction = 'OUT'),
    FOREIGN KEY (session_id) REFERENCES cash_sessions (id),
    FOREIGN KEY (expense_id) REFERENCES expenses (id),
    FOREIGN KEY (recorded_by) REFERENCES users (id)
);

CREATE TABLE notifications (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    event_key VARCHAR(120) NOT NULL,
    title VARCHAR(150) NOT NULL,
    message VARCHAR(800) NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    read_at DATETIME(6),
    UNIQUE (user_id, event_key),
    INDEX ix_notifications_unread (user_id, read_at, created_at),
    FOREIGN KEY (user_id) REFERENCES users (id)
);

CREATE TABLE audit_logs (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    actor_id BIGINT,
    action VARCHAR(80) NOT NULL,
    entity_type VARCHAR(80) NOT NULL,
    entity_id BIGINT,
    details JSON,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    INDEX ix_audit_entity (entity_type, entity_id, created_at),
    FOREIGN KEY (actor_id) REFERENCES users (id)
);

CREATE TABLE app_settings (
    setting_key VARCHAR(100) PRIMARY KEY,
    setting_value JSON NOT NULL,
    updated_by BIGINT,
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    FOREIGN KEY (updated_by) REFERENCES users (id)
);

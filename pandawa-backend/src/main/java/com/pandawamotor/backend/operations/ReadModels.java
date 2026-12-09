package com.pandawamotor.backend.operations;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
final class ReadModels {
    private final Database db;
    private final Accounts accounts;
    private final Catalog catalog;
    private final Inventory inventory;
    private final Sales sales;
    private final Workshop workshop;

    ReadModels(Database db, Accounts accounts, Catalog catalog, Inventory inventory, Sales sales, Workshop workshop) {
        this.db = db;
        this.accounts = accounts;
        this.catalog = catalog;
        this.inventory = inventory;
        this.sales = sales;
        this.workshop = workshop;
    }

    List<Map<String, Object>> data(Operator user, String view, String query, int page, Long parent) {
        if (query.length() > 150 || page < 0 || page > 1000) {
            throw Problem.input("Pencarian atau nomor halaman tidak sah.");
        }
        int offset = page * 200;
        return switch (view) {
            case "products" -> catalog.products(user, query, offset);
            case "customers" -> catalog.customers(user, query, offset);
            case "vehicles" -> catalog.vehicles(user, query, offset);
            case "addresses" -> catalog.addresses(user, parent);
            case "users" -> accounts.users(user);
            case "stock" -> inventory.stock(user, query, offset);
            case "movements" -> inventory.history(user, offset);
            case "cart" -> sales.cart(user);
            case "services" -> workshop.services(user);
            case "orders" -> orders(user, query, offset);
            case "invoices" -> invoices(user, query, offset);
            case "bookings" -> bookings(user, query, offset);
            case "work-orders" -> workOrders(user, query, offset);
            case "cash" -> cash(user, offset);
            case "notifications" -> db.rows("""
                SELECT id,title,message,read_at IS NOT NULL AS is_read,created_at
                FROM notifications WHERE user_id=? ORDER BY id DESC LIMIT 200 OFFSET ?
                """, user.id(), offset);
            case "categories" -> db.rows("SELECT id,code,name FROM categories WHERE active ORDER BY name");
            case "brands" -> db.rows("SELECT id,name FROM brands WHERE active ORDER BY name");
            case "locations" -> staff(user, "SELECT id,code,name FROM stock_locations WHERE active ORDER BY name");
            case "bays" -> staff(user, "SELECT id,code,name FROM workshop_bays WHERE active ORDER BY name");
            case "mechanics" -> staff(user, """
                SELECT e.id,e.employee_code AS code,e.full_name AS name,e.specialties,
                    (SELECT COUNT(*) FROM work_order_mechanics m JOIN work_orders w ON w.id=m.work_order_id
                     WHERE m.employee_id=e.id AND w.status NOT IN ('COMPLETED','CANCELLED')) AS workload
                    FROM employees e JOIN users u ON u.id=e.user_id JOIN roles r ON r.id=u.role_id
                    WHERE e.active AND u.active AND r.code='MECHANIC' ORDER BY e.full_name,e.id
                """);
            case "shifts" -> shifts(user, offset);
            case "suppliers" -> owner(user, """
                SELECT id,supplier_code AS code,name,contact_name AS contact,phone,email,address_text AS address,active
                FROM suppliers WHERE LOCATE(LOWER(?),LOWER(name))>0 ORDER BY name,id LIMIT 200 OFFSET ?
                """, query, offset);
            case "purchases" -> owner(user, """
                SELECT p.id,p.purchase_number AS number,s.name AS supplier,p.status,p.created_at,
                    (SELECT SUM(ordered_qty*unit_cost) FROM purchase_items i WHERE i.purchase_id=p.id) AS total
                FROM purchases p JOIN suppliers s ON s.id=p.supplier_id
                WHERE LOCATE(LOWER(?),LOWER(CONCAT_WS(' ',p.purchase_number,s.name,p.status)))>0
                ORDER BY p.id DESC LIMIT 200 OFFSET ?
                """, query, offset);
            case "purchase-items" -> owner(user, """
                SELECT i.id,p.name,p.sku,i.ordered_qty AS quantity,i.unit_cost AS cost,
                    i.ordered_qty-COALESCE((SELECT SUM(r.received_qty) FROM purchase_receipt_items r
                      WHERE r.purchase_item_id=i.id),0) AS remaining
                FROM purchase_items i JOIN products p ON p.id=i.product_id WHERE i.purchase_id=? ORDER BY p.name
                """, parent);
            case "vouchers" -> owner(user, """
                SELECT id,code,discount_type AS type,discount_value AS value,quota,starts_at,ends_at,active
                FROM vouchers ORDER BY id DESC LIMIT 200 OFFSET ?
                """, offset);
            case "expenses" -> owner(user, """
                SELECT id,category,description,amount,voided_at IS NOT NULL AS cancelled,
                    DATE(CONVERT_TZ(occurred_at,'+00:00','+07:00')) AS date
                FROM expenses ORDER BY occurred_at DESC,id DESC LIMIT 200 OFFSET ?
                """, offset);
            case "audit" -> owner(user, """
                SELECT a.id,u.username,a.action,a.entity_type AS entity,a.entity_id,a.created_at
                FROM audit_logs a LEFT JOIN users u ON u.id=a.actor_id
                ORDER BY a.id DESC LIMIT 200 OFFSET ?
                """, offset);
            case "contacts" -> db.rows("""
                SELECT id,contact_type AS type,contact_value AS value,display_label AS label,is_public AS public
                FROM company_contacts WHERE is_public OR ? ORDER BY display_order,id
                """, user.manages());
            case "clients" -> db.rows("""
                SELECT id,client_name AS name,client_category AS category,active FROM company_clients
                WHERE active OR ? ORDER BY display_order,id
                """, user.manages());
            case "gallery" -> db.rows("""
                SELECT id,image_key,title,description,category,active,display_order AS position FROM company_gallery
                WHERE active OR ? ORDER BY display_order,id
                """, user.manages());
            case "legal" -> owner(user, """
                SELECT id,document_type AS type,document_number AS number,issuer,notes FROM company_legal_documents
                ORDER BY id
                """);
            case "product-photos" -> productPhotos(user, parent);
            default -> throw Problem.missing();
        };
    }

    private List<Map<String, Object>> productPhotos(Operator user, Long id) {
        return db.rows("""
            SELECT i.id,i.image_key FROM product_images i JOIN products p ON p.id=i.product_id
            WHERE p.id=? AND (p.active OR ?) ORDER BY i.display_order,i.id
            """, id, user.manages());
    }

    private List<Map<String, Object>> shifts(Operator user, int offset) {
        user.require("OWNER", "MECHANIC", "CASHIER");
        Long mechanic = user.is("MECHANIC") ? user.id() : null;
        return db.rows("""
            SELECT s.id,e.full_name AS mechanic,
                DATE_FORMAT(CONVERT_TZ(s.starts_at,'+00:00','+07:00'),'%Y-%m-%d %H:%i') AS starts,
                DATE_FORMAT(CONVERT_TZ(s.ends_at,'+00:00','+07:00'),'%Y-%m-%d %H:%i') AS ends
            FROM mechanic_schedules s JOIN employees e ON e.id=s.employee_id
            WHERE (? IS NULL OR e.user_id=?) ORDER BY s.starts_at DESC,s.id DESC LIMIT 200 OFFSET ?
            """, mechanic, mechanic, offset);
    }

    private List<Map<String, Object>> orders(Operator user, String query, int offset) {
        user.require("OWNER", "CASHIER", "CUSTOMER");
        Long own = customerFilter(user);
        return db.rows("""
            SELECT o.id,o.order_number AS number,o.channel,o.status,
                COALESCE(c.full_name,'Pelanggan umum') AS customer,o.total,i.id AS invoice_id,
                COALESCE((SELECT SUM(CASE WHEN refund_of_id IS NULL THEN amount ELSE -amount END)
                    FROM payments p WHERE p.invoice_id=i.id),0) AS paid,o.created_at
            FROM orders o LEFT JOIN customers c ON c.id=o.customer_id LEFT JOIN invoices i ON i.order_id=o.id
            WHERE (? IS NULL OR o.customer_id=?) AND LOCATE(LOWER(?),LOWER(CONCAT_WS(' ',o.order_number,c.full_name,o.status)))>0
            ORDER BY o.id DESC LIMIT 200 OFFSET ?
            """, own, own, query, offset);
    }

    private List<Map<String, Object>> invoices(Operator user, String query, int offset) {
        user.require("OWNER", "CASHIER", "CUSTOMER");
        Long own = customerFilter(user);
        return db.rows("""
            SELECT i.id,i.invoice_number AS number,i.status,i.total,
                COALESCE((SELECT SUM(CASE WHEN refund_of_id IS NULL THEN amount ELSE -amount END)
                    FROM payments p WHERE p.invoice_id=i.id),0) AS paid,
                JSON_UNQUOTE(JSON_EXTRACT(i.billing_snapshot,'$.customer')) AS customer,i.issued_at
            FROM invoices i LEFT JOIN orders o ON o.id=i.order_id LEFT JOIN work_orders w ON w.id=i.work_order_id
            WHERE (? IS NULL OR COALESCE(o.customer_id,w.customer_id)=?)
                AND LOCATE(LOWER(?),LOWER(CONCAT_WS(' ',i.invoice_number,
                    JSON_UNQUOTE(JSON_EXTRACT(i.billing_snapshot,'$.customer')),i.status)))>0
            ORDER BY i.id DESC LIMIT 200 OFFSET ?
            """, own, own, query, offset);
    }

    Map<String, Object> invoice(Operator user, long id) {
        user.require("OWNER", "CASHIER", "CUSTOMER");
        Long own = customerFilter(user);
        var invoice = db.one("""
            SELECT i.id,i.invoice_number AS number,i.status,i.total,i.billing_snapshot,i.order_id,i.work_order_id,
                DATE_FORMAT(CONVERT_TZ(i.issued_at,'+00:00','+07:00'),'%Y-%m-%d %H:%i') AS issued
            FROM invoices i LEFT JOIN orders o ON o.id=i.order_id LEFT JOIN work_orders w ON w.id=i.work_order_id
            WHERE i.id=? AND (? IS NULL OR COALESCE(o.customer_id,w.customer_id)=?)
            """, id, own, own);
        var lines = invoice.get("order_id") != null
            ? db.rows("""
                SELECT id,name_snapshot AS name,quantity,unit_price AS price,line_total AS total
                FROM order_items WHERE order_id=? ORDER BY id
                """, invoice.get("order_id"))
            : db.rows("""
                SELECT id,description_snapshot AS name,quantity,unit_price AS price,quantity*unit_price AS total
                FROM work_order_items WHERE work_order_id=? ORDER BY id
                """, invoice.get("work_order_id"));
        var payments = db.rows("""
            SELECT id,method,amount,refund_of_id,tendered_cash,
                CASE WHEN tendered_cash IS NULL THEN NULL ELSE tendered_cash-amount END AS change_due,
                DATE_FORMAT(CONVERT_TZ(received_at,'+00:00','+07:00'),'%Y-%m-%d %H:%i') AS date
            FROM payments WHERE invoice_id=? ORDER BY id
            """, id);
        var bill = db.decode((String) invoice.remove("billing_snapshot"));
        invoice.put("billing", bill);
        invoice.put("items", lines);
        invoice.put("payments", payments);
        invoice.put("paid", sales.netPayment(id));
        invoice.put("discount", invoice.get("order_id") == null ? BigDecimal.ZERO : db.amount(
            "SELECT discount FROM orders WHERE id=?", invoice.get("order_id")));
        return invoice;
    }

    private List<Map<String, Object>> bookings(Operator user, String query, int offset) {
        user.require("OWNER", "CASHIER", "MECHANIC", "CUSTOMER");
        Long own = customerFilter(user);
        Long mechanic = user.is("MECHANIC") ? user.id() : null;
        return db.rows("""
            SELECT b.id,b.booking_number AS number,c.full_name AS customer,v.plate_number AS plate,b.status,b.complaint,
                b.estimated_cost AS estimate,
                DATE_FORMAT(CONVERT_TZ(b.starts_at,'+00:00','+07:00'),'%Y-%m-%d %H:%i') AS starts,
                DATE_FORMAT(CONVERT_TZ(b.ends_at,'+00:00','+07:00'),'%Y-%m-%d %H:%i') AS ends,
                (SELECT GROUP_CONCAT(s.name ORDER BY s.name) FROM booking_services bs
                   JOIN service_packages s ON s.id=bs.service_id WHERE bs.booking_id=b.id) AS service
            FROM bookings b JOIN customers c ON c.id=b.customer_id JOIN vehicles v ON v.id=b.vehicle_id
            WHERE (? IS NULL OR b.customer_id=?) AND (? IS NULL OR EXISTS(
                SELECT 1 FROM booking_mechanics bm JOIN employees e ON e.id=bm.employee_id WHERE bm.booking_id=b.id AND e.user_id=?))
                AND LOCATE(LOWER(?),LOWER(CONCAT_WS(' ',b.booking_number,c.full_name,v.plate_number,b.status)))>0
            ORDER BY b.starts_at DESC,b.id DESC LIMIT 200 OFFSET ?
            """, own, own, mechanic, mechanic, query, offset);
    }

    private List<Map<String, Object>> workOrders(Operator user, String query, int offset) {
        user.require("OWNER", "CASHIER", "MECHANIC", "CUSTOMER");
        Long own = customerFilter(user);
        Long mechanic = user.is("MECHANIC") ? user.id() : null;
        return db.rows("""
            SELECT w.id,w.work_order_number AS number,c.full_name AS customer,v.plate_number AS plate,
                w.status,w.complaint,w.diagnosis,w.created_at,
                (SELECT MAX(estimate_version) FROM work_order_approvals a WHERE a.work_order_id=w.id) AS version,
                (SELECT a.estimate_total FROM work_order_approvals a WHERE a.work_order_id=w.id
                    ORDER BY a.estimate_version DESC LIMIT 1) AS estimate,
                (SELECT invoice.id FROM invoices invoice WHERE invoice.work_order_id=w.id) AS invoice_id
            FROM work_orders w JOIN customers c ON c.id=w.customer_id JOIN vehicles v ON v.id=w.vehicle_id
            WHERE (? IS NULL OR w.customer_id=?) AND (? IS NULL OR EXISTS(
                SELECT 1 FROM work_order_mechanics wm JOIN employees e ON e.id=wm.employee_id
                    WHERE wm.work_order_id=w.id AND e.user_id=?))
                AND LOCATE(LOWER(?),LOWER(CONCAT_WS(' ',w.work_order_number,c.full_name,v.plate_number,w.status)))>0
            ORDER BY w.id DESC LIMIT 200 OFFSET ?
            """, own, own, mechanic, mechanic, query, offset);
    }

    Map<String, Object> workDetail(Operator user, long id) {
        var work = workshop.work(user, id);
        work.put("items", db.rows("""
            SELECT description_snapshot AS name,quantity,unit_price AS price FROM work_order_items WHERE work_order_id=?
            ORDER BY id
            """, id));
        work.put("history", db.rows("""
            SELECT status,notes,DATE_FORMAT(CONVERT_TZ(changed_at,'+00:00','+07:00'),'%Y-%m-%d %H:%i') AS date
            FROM work_order_status_history WHERE work_order_id=? ORDER BY id
            """, id));
        work.put("photos", db.rows("SELECT id,media_key AS image_key,caption FROM work_order_media WHERE work_order_id=?", id));
        return work;
    }

    Map<String, Object> profile() {
        return db.one("""
            SELECT id,brand_name AS brand,legal_name,tagline,about_description AS description,
                office_address AS address,city,postal_code,logo_key,founder,founded_date
            FROM company_profiles WHERE profile_key='MAIN'
            """);
    }

    private List<Map<String, Object>> cash(Operator user, int offset) {
        user.require("OWNER", "CASHIER");
        return db.rows("""
            SELECT s.id,u.username,s.opened_at,s.closed_at,s.opening_cash,s.counted_cash,
                s.opening_cash + COALESCE((SELECT SUM(CASE WHEN p.refund_of_id IS NULL THEN p.amount ELSE -p.amount END)
                    FROM payments p WHERE p.cash_session_id=s.id),0)
                + COALESCE((SELECT SUM(CASE WHEN m.direction='IN' THEN m.amount ELSE -m.amount END)
                    FROM cash_movements m WHERE m.session_id=s.id),0) AS expected
            FROM cash_sessions s JOIN users u ON u.id=s.cashier_id WHERE (? OR s.cashier_id=?)
            ORDER BY s.id DESC LIMIT 200 OFFSET ?
            """, user.manages(), user.id(), offset);
    }

    Map<String, Object> report(Operator user, String from, String to) {
        user.require("OWNER");
        LocalDate today = LocalDate.now(Database.JAKARTA);
        LocalDate start = from == null ? today.withDayOfMonth(1) : new Fields(Map.of("from", from)).date("from");
        LocalDate end = to == null ? today : new Fields(Map.of("to", to)).date("to");
        if (end.isBefore(start) || end.isAfter(start.plusYears(2))) {
            throw Problem.input("Pilih rentang tanggal yang valid dan maksimal dua tahun.");
        }
        LocalDateTime lower = Database.utc(start.atStartOfDay());
        LocalDateTime upper = Database.utc(end.plusDays(1).atStartOfDay());
        BigDecimal salesRevenue = db.amount("""
            SELECT SUM(i.total) FROM invoices i JOIN orders o ON o.id=i.order_id
            WHERE i.status='ISSUED' AND o.status='FULFILLED' AND i.issued_at>=? AND i.issued_at<?
            """, lower, upper);
        BigDecimal services = db.amount("""
            SELECT SUM(i.total) FROM invoices i JOIN work_orders w ON w.id=i.work_order_id
            WHERE i.status='ISSUED' AND w.status='COMPLETED' AND i.issued_at>=? AND i.issued_at<?
            """, lower, upper);
        BigDecimal cost = db.amount("""
            SELECT SUM(-m.quantity_delta*m.unit_cost) FROM stock_movements m
            LEFT JOIN order_items oi ON oi.id=m.order_item_id LEFT JOIN work_order_items wi ON wi.id=m.work_order_item_id
            JOIN invoices i ON (i.order_id=oi.order_id OR i.work_order_id=wi.work_order_id)
            LEFT JOIN orders o ON o.id=i.order_id LEFT JOIN work_orders w ON w.id=i.work_order_id
            WHERE i.status='ISSUED' AND (o.status='FULFILLED' OR w.status='COMPLETED')
                AND m.reason IN ('SALE','WORK_ORDER','RETURN') AND i.issued_at>=? AND i.issued_at<?
            """, lower, upper);
        BigDecimal paid = db.amount("""
            SELECT SUM(CASE WHEN refund_of_id IS NULL THEN amount ELSE -amount END)
            FROM payments WHERE received_at>=? AND received_at<? AND method<>'QRIS_DEMO'
            """, lower, upper);
        BigDecimal expenses = db.amount("SELECT SUM(amount) FROM expenses WHERE voided_at IS NULL AND occurred_at>=? AND occurred_at<?",
            lower, upper);
        BigDecimal outstanding = db.amount("""
            SELECT SUM(i.total-COALESCE((SELECT SUM(CASE WHEN refund_of_id IS NULL THEN amount ELSE -amount END)
                FROM payments p WHERE p.invoice_id=i.id),0)) FROM invoices i WHERE i.status='ISSUED'
            """);
        var report = new LinkedHashMap<String, Object>();
        report.put("sales", salesRevenue);
        report.put("services", services);
        report.put("revenue", salesRevenue.add(services));
        report.put("cost", cost);
        report.put("gross", salesRevenue.add(services).subtract(cost));
        report.put("expenses", expenses);
        report.put("operating", salesRevenue.add(services).subtract(cost).subtract(expenses));
        report.put("paid", paid);
        report.put("outstanding", outstanding);
        report.put("customers", db.count("SELECT COUNT(*) FROM customers WHERE active"));
        report.put("products", db.count("SELECT COUNT(*) FROM products WHERE active"));
        report.put("bookings", db.count("SELECT COUNT(*) FROM bookings WHERE status IN ('PENDING','CONFIRMED','CHECKED_IN')"));
        report.put("workOrders", db.count("SELECT COUNT(*) FROM work_orders WHERE status NOT IN ('COMPLETED','CANCELLED')"));
        report.put("lowStock", db.count("SELECT COUNT(*) FROM inventory_balances WHERE stock_qty-reserved_qty<minimum_qty"));
        report.put("trend", db.rows("""
            SELECT DATE(CONVERT_TZ(i.issued_at,'+00:00','+07:00')) AS date,SUM(i.total) AS total
            FROM invoices i LEFT JOIN orders o ON o.id=i.order_id LEFT JOIN work_orders w ON w.id=i.work_order_id
            WHERE i.status='ISSUED' AND (o.status='FULFILLED' OR w.status='COMPLETED') AND i.issued_at>=? AND i.issued_at<?
            GROUP BY 1 ORDER BY 1
            """, lower, upper));
        report.put("top", db.rows("""
            SELECT oi.name_snapshot AS product,SUM(oi.quantity) AS quantity
            FROM order_items oi JOIN orders o ON o.id=oi.order_id JOIN invoices i ON i.order_id=o.id
            WHERE o.status='FULFILLED' AND i.status='ISSUED' AND i.issued_at>=? AND i.issued_at<?
            GROUP BY oi.name_snapshot ORDER BY quantity DESC,product LIMIT 10
            """, lower, upper));
        return report;
    }

    private Long customerFilter(Operator user) {
        return user.is("CUSTOMER") ? accounts.customerId(user, null) : null;
    }

    private List<Map<String, Object>> staff(Operator user, String sql, Object... params) {
        user.require("OWNER", "CASHIER", "MECHANIC");
        return db.rows(sql, params);
    }

    private List<Map<String, Object>> owner(Operator user, String sql, Object... params) {
        user.require("OWNER");
        return db.rows(sql, params);
    }
}

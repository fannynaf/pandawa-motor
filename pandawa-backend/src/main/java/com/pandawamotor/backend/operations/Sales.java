package com.pandawamotor.backend.operations;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
final class Sales {
    private final Database db;
    private final Inventory inventory;
    private final Accounts accounts;

    Sales(Database db, Inventory inventory, Accounts accounts) {
        this.db = db;
        this.inventory = inventory;
        this.accounts = accounts;
    }

    record Line(long product, int units, String name, String sku, BigDecimal price, Inventory.Balance balance) {}

    Map<String, Object> checkout(Operator user, Fields fields) {
        user.require("OWNER", "CASHIER", "CUSTOMER");
        boolean customerOrder = user.is("CUSTOMER");
        Long customer = fields.optionalId("customerId");
        if (customerOrder || customer != null) {
            customer = accounts.customerId(user, customer);
        }
        var requested = new ArrayList<>(fields.lines("items"));
        requested.sort(Comparator.comparingLong(line -> line.id("productId")));
        String voucherCode = fields.optional("voucher", 40);
        Map<String, Object> voucher = voucherCode == null ? null : lockVoucher(voucherCode);
        long where = inventory.location(fields.optionalId("locationId"));
        List<Line> lines = new ArrayList<>();
        var unique = new HashSet<Long>();
        BigDecimal subtotal = BigDecimal.ZERO;
        for (Fields requestedLine : requested) {
            long id = requestedLine.id("productId");
            int units = requestedLine.count("quantity", 1, 1_000_000);
            if (!unique.add(id)) {
                throw Problem.input("Gabungkan baris produk yang sama di keranjang.");
            }
            var product = db.one("SELECT name,sku,selling_price FROM products WHERE id=? AND active", id);
            var balance = inventory.lock(id, where);
            if (balance.available() < units) {
                throw Problem.conflict("Stok " + product.get("name") + " tersisa " + balance.available() + ".");
            }
            BigDecimal price = Database.money(product, "selling_price");
            lines.add(new Line(id, units, (String) product.get("name"), (String) product.get("sku"), price, balance));
            subtotal = subtotal.add(price.multiply(BigDecimal.valueOf(units)));
        }
        if (subtotal.compareTo(Fields.MAX_MONEY) > 0) {
            throw Problem.input("Jumlah penjualan melampaui batas tagihan.");
        }
        BigDecimal discount = voucher == null ? fields.zeroIfBlank("discount") : voucherDiscount(voucher, subtotal);
        if (discount.compareTo(subtotal) > 0 || !user.manages() && voucher == null && discount.signum() > 0) {
            throw Problem.input("Diskon ini tidak diizinkan.");
        }
        String address = fields.optional("address", 500);
        Long addressId = fields.optionalId("addressId");
        if (addressId != null) {
            address = (String) db.one("SELECT address_text FROM customer_addresses WHERE id=? AND customer_id=?",
                addressId, customer).get("address_text");
        }
        String orderNumber = Database.document("ORD");
        long order = db.insert("""
            INSERT INTO orders(customer_id,created_by,order_number,request_id,channel,status,fulfillment_address,subtotal,discount)
            VALUES (?,?,?,?,?,?,?,?,?)
            """, customer, user.id(), orderNumber, fields.requestId(), customerOrder ? "SELF_SERVICE" : "POS",
            customerOrder ? "PENDING" : "FULFILLED", address, subtotal, discount);
        for (Line line : lines) {
            long item = db.insert("""
                INSERT INTO order_items(order_id,product_id,sku_snapshot,name_snapshot,quantity,unit_price) VALUES (?,?,?,?,?,?)
                """, order, line.product(), line.sku(), line.name(), line.units(), line.price());
            if (customerOrder) {
                inventory.reserve(line.balance(), line.units());
                db.execute("""
                    INSERT INTO stock_reservations(order_item_id,product_id,location_id,quantity,expires_at)
                    VALUES (?,?,?,?,DATE_ADD(UTC_TIMESTAMP(6), INTERVAL 1 DAY))
                    """, item, line.product(), where, line.units());
            } else {
                inventory.move(user, line.balance(), -line.units(), line.balance().cost(), "SALE", "SALE-" + item,
                    null, null, item, null, null, null);
            }
        }
        if (voucher != null && discount.signum() > 0) {
            db.execute("INSERT INTO voucher_usages(order_id,voucher_id,discount_amount) VALUES (?,?,?)",
                order, Database.number(voucher, "id"), discount);
        }
        if (customerOrder) {
            db.execute("DELETE ci FROM cart_items ci JOIN carts c ON c.id=ci.cart_id WHERE c.customer_id=?", customer);
        }
        long invoice = issue(order, null, customer, subtotal.subtract(discount));
        if (!customerOrder && fields.optionalMoney("payment") != null && fields.money("payment").signum() > 0) {
            recordPayment(user, invoice, fields);
        }
        db.audit(user, "CHECKOUT", "ORDER", order);
        return Map.of("id", order, "number", orderNumber, "invoiceId", invoice);
    }

    private Map<String, Object> lockVoucher(String code) {
        var voucher = db.rows("""
            SELECT id,discount_type,discount_value,quota FROM vouchers
            WHERE code=? AND active AND starts_at<=UTC_TIMESTAMP(6) AND ends_at>UTC_TIMESTAMP(6) FOR UPDATE
            """, code.toUpperCase(Locale.ROOT)).stream().findFirst()
            .orElseThrow(() -> Problem.input("Voucher tidak tersedia atau sudah kedaluwarsa."));
        if (voucher.get("quota") != null && db.count("""
                SELECT COUNT(*) FROM voucher_usages v JOIN orders o ON o.id=v.order_id
                WHERE v.voucher_id=? AND o.status<>'CANCELLED'
                """, voucher.get("id")) >= Database.number(voucher, "quota")) {
            throw Problem.conflict("Kuota voucher sudah habis.");
        }
        return voucher;
    }

    private BigDecimal voucherDiscount(Map<String, Object> voucher, BigDecimal base) {
        BigDecimal value = Database.money(voucher, "discount_value");
        return "PERCENT".equals(voucher.get("discount_type"))
            ? base.multiply(value).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP)
            : base.min(value);
    }

    long voucher(Operator user, Fields fields) {
        user.require("OWNER");
        String type = fields.selected("type", "FIXED", "PERCENT");
        BigDecimal value = fields.money("value");
        var starts = Database.utc(fields.dateTime("starts"));
        var ends = Database.utc(fields.dateTime("ends"));
        if (value.signum() == 0 || "PERCENT".equals(type) && value.compareTo(BigDecimal.valueOf(100)) > 0
                || !ends.isAfter(starts)) {
            throw Problem.input("Nilai diskon atau masa berlaku tidak sah.");
        }
        Integer quota = fields.optional("quota", 10) == null ? null : fields.count("quota", 1, 1_000_000);
        long id = db.insert("""
            INSERT INTO vouchers(code,discount_type,discount_value,quota,starts_at,ends_at) VALUES (?,?,?,?,?,?)
            """, fields.text("code", 40).toUpperCase(Locale.ROOT), type, value, quota, starts, ends);
        db.audit(user, "CREATE", "VOUCHER", id);
        return id;
    }

    long saveCart(Operator user, Fields fields) {
        user.require("CUSTOMER");
        long customer = accounts.customerId(user, null);
        db.execute("INSERT INTO carts(customer_id) VALUES (?) ON DUPLICATE KEY UPDATE customer_id=customer_id", customer);
        long cart = Database.number(db.one("SELECT id FROM carts WHERE customer_id=? FOR UPDATE", customer), "id");
        db.execute("DELETE FROM cart_items WHERE cart_id=?", cart);
        if (fields.values().get("items") instanceof List<?> list && list.isEmpty()) {
            return cart;
        }
        for (Fields line : fields.lines("items")) {
            long id = line.id("productId");
            db.one("SELECT id FROM products WHERE id=? AND active", id);
            db.execute("INSERT INTO cart_items(cart_id,product_id,quantity) VALUES (?,?,?)",
                cart, id, line.count("quantity", 1, 1_000_000));
        }
        return cart;
    }

    List<Map<String, Object>> cart(Operator user) {
        user.require("CUSTOMER");
        return db.rows("""
            SELECT p.id,p.name,p.sku,p.selling_price AS price,i.quantity FROM carts c
            JOIN cart_items i ON i.cart_id=c.id JOIN products p ON p.id=i.product_id
            WHERE c.customer_id=? AND p.active ORDER BY p.name,p.id
            """, accounts.customerId(user, null));
    }

    long orderState(Operator user, Fields fields) {
        user.require("OWNER", "CASHIER", "CUSTOMER");
        long order = fields.id("id");
        var row = db.one("SELECT customer_id,status FROM orders WHERE id=? FOR UPDATE", order);
        String next = fields.selected("status", "CONFIRMED", "FULFILLED", "CANCELLED");
        if (user.is("CUSTOMER")) {
            accounts.customerId(user, row.get("customer_id") == null ? 0L : Database.number(row, "customer_id"));
            if (!"CANCELLED".equals(next) || !"PENDING".equals(row.get("status"))) {
                throw Problem.forbidden();
            }
        }
        String current = (String) row.get("status");
        if ("CANCELLED".equals(current) || "FULFILLED".equals(current) && !"CANCELLED".equals(next)) {
            throw Problem.conflict("Status pesanan ini tidak dapat dipindah.");
        }
        if ("CONFIRMED".equals(next) && !"PENDING".equals(current)) {
            throw Problem.conflict("Konfirmasi hanya tersedia untuk pesanan menunggu.");
        }
        if ("CANCELLED".equals(next) && "FULFILLED".equals(current)) {
            user.require("OWNER");
        }
        long invoice = Database.number(db.one("SELECT id FROM invoices WHERE order_id=? FOR UPDATE", order), "id");
        if ("CANCELLED".equals(next) && netPayment(invoice).signum() > 0) {
            throw Problem.conflict("Kembalikan semua pembayaran sebelum membatalkan pesanan.");
        }
        if (!"CANCELLED".equals(next) && !"FULFILLED".equals(current) && db.count("""
                SELECT COUNT(*) FROM stock_reservations s JOIN order_items i ON i.id=s.order_item_id
                WHERE i.order_id=? AND s.status='ACTIVE' AND s.expires_at <= UTC_TIMESTAMP(6)
                """, order) > 0) {
            throw Problem.conflict("Cadangan stok berakhir. Batalkan pesanan agar stok kembali tersedia.");
        }
        if ("FULFILLED".equals(next) || "CANCELLED".equals(next)) {
            var reserved = db.rows("""
                SELECT s.order_item_id,s.product_id,s.location_id,s.quantity FROM stock_reservations s
                JOIN order_items i ON i.id=s.order_item_id WHERE i.order_id=? AND s.status='ACTIVE'
                ORDER BY s.product_id,s.location_id,s.order_item_id
                """, order);
            for (var line : reserved) {
                long item = Database.number(line, "order_item_id");
                long product = Database.number(line, "product_id");
                long location = Database.number(line, "location_id");
                int quantity = ((Number) line.get("quantity")).intValue();
                var balance = inventory.lock(product, location);
                inventory.release(balance, quantity);
                if ("FULFILLED".equals(next)) {
                    inventory.move(user, inventory.lock(product, location), -quantity, balance.cost(), "SALE",
                        "SALE-" + item, null, null, item, null, null, null);
                }
                db.execute("UPDATE stock_reservations SET status=? WHERE order_item_id=? AND location_id=?",
                    "FULFILLED".equals(next) ? "CONSUMED" : "RELEASED", item, location);
            }
        }
        if ("CANCELLED".equals(next)) {
            if ("FULFILLED".equals(current)) {
                reverseSale(user, order, fields.text("reason", 500));
            }
            db.execute("UPDATE invoices SET status='VOID' WHERE id=?", invoice);
        }
        db.execute("UPDATE orders SET status=? WHERE id=?", next, order);
        db.audit(user, next, "ORDER", order);
        if (row.get("customer_id") != null) {
            notifyCustomer(Database.number(row, "customer_id"), "ORDER-" + order + "-" + next,
                "Pesanan diperbarui", "Status pesanan Anda kini " + next + ".");
        }
        return order;
    }

    private void reverseSale(Operator user, long order, String reason) {
        var lines = db.rows("""
            SELECT m.id,m.order_item_id,m.product_id,m.location_id,m.quantity_delta,m.unit_cost
            FROM stock_movements m JOIN order_items i ON i.id=m.order_item_id
            WHERE i.order_id=? AND m.reason='SALE' ORDER BY m.product_id,m.location_id,m.id
            """, order);
        for (var movement : lines) {
            long id = Database.number(movement, "id");
            var balance = inventory.lock(Database.number(movement, "product_id"), Database.number(movement, "location_id"));
            inventory.move(user, balance, -((Number) movement.get("quantity_delta")).intValue(),
                Database.money(movement, "unit_cost"), "RETURN", "REV-" + id, reason, null,
                Database.number(movement, "order_item_id"), null, id, null);
        }
    }

    long review(Operator user, Fields fields) {
        user.require("CUSTOMER");
        long item = fields.id("itemId");
        long customer = accounts.customerId(user, null);
        var invoice = db.one("""
            SELECT i.id,i.total FROM order_items oi JOIN orders o ON o.id=oi.order_id
            JOIN invoices i ON i.order_id=o.id
            WHERE oi.id=? AND o.customer_id=? AND o.status='FULFILLED' AND i.status='ISSUED'
            """, item, customer);
        if (netPayment(Database.number(invoice, "id")).compareTo(Database.money(invoice, "total")) < 0) {
            throw Problem.conflict("Ulasan tersedia setelah pembayaran lunas.");
        }
        return db.insert("INSERT INTO product_reviews(order_item_id,rating,comment) VALUES (?,?,?)",
            item, fields.count("rating", 1, 5), fields.optional("comment", 2000));
    }

    long issue(Long order, Long work, Long customer, BigDecimal total) {
        if (total.signum() < 0 || total.compareTo(Fields.MAX_MONEY) > 0) {
            throw Problem.input("Jumlah invoice di luar batas.");
        }
        var profile = db.one("""
            SELECT id,brand_name,legal_name,office_address FROM company_profiles WHERE profile_key='MAIN'
            """);
        var contacts = db.rows("""
            SELECT contact_type,contact_value,display_label FROM company_contacts
            WHERE company_id=? AND is_public ORDER BY display_order,id
            """, profile.get("id"));
        String name = customer == null ? "Pelanggan umum"
            : (String) db.one("SELECT full_name FROM customers WHERE id=?", customer).get("full_name");
        return db.insert("""
            INSERT INTO invoices(order_id,work_order_id,invoice_number,total,billing_snapshot) VALUES (?,?,?,?,?)
            """, order, work, Database.document("INV"), total,
            db.encode(Map.of("company", profile, "contacts", contacts, "customer", name)));
    }

    BigDecimal netPayment(long invoice) {
        return db.amount("""
            SELECT COALESCE(SUM(CASE WHEN refund_of_id IS NULL THEN amount ELSE -amount END),0)
            FROM payments WHERE invoice_id=?
            """, invoice);
    }

    long recordPayment(Operator user, long invoice, Fields fields) {
        user.require("OWNER", "CASHIER");
        var bill = db.one("SELECT status,total FROM invoices WHERE id=? FOR UPDATE", invoice);
        BigDecimal remaining = Database.money(bill, "total").subtract(netPayment(invoice));
        BigDecimal amount = fields.money("payment");
        if (!"ISSUED".equals(bill.get("status")) || amount.signum() == 0 || remaining.compareTo(amount) < 0) {
            throw Problem.conflict("Nominal pembayaran harus positif dan tidak melebihi sisa tagihan.");
        }
        String method = fields.selected("method", "CASH", "TRANSFER", "QRIS_DEMO");
        Long session = null;
        BigDecimal tendered = null;
        String proof = null;
        if ("CASH".equals(method)) {
            session = openSession(user);
            tendered = fields.money("tendered");
            if (tendered.compareTo(amount) < 0) {
                throw Problem.input("Uang tunai yang diterima kurang.");
            }
        } else if ("TRANSFER".equals(method)) {
            proof = fields.text("reference", 120);
        }
        long id = db.insert("""
            INSERT INTO payments(invoice_id,cash_session_id,recorded_by,request_id,method,amount,tendered_cash,external_reference)
            VALUES (?,?,?,?,?,?,?,?)
            """, invoice, session, user.id(), fields.requestId(), method, amount, tendered, proof);
        db.audit(user, "PAY", "INVOICE", invoice);
        return id;
    }

    long refund(Operator user, Fields fields) {
        user.require("OWNER");
        long original = fields.id("paymentId");
        var prior = db.one("SELECT invoice_id,method,amount,refund_of_id FROM payments WHERE id=?", original);
        long invoice = Database.number(prior, "invoice_id");
        db.one("SELECT id FROM invoices WHERE id=? FOR UPDATE", invoice);
        BigDecimal amount = fields.money("amount");
        BigDecimal returned = db.amount("SELECT COALESCE(SUM(amount),0) FROM payments WHERE refund_of_id=?", original);
        if (prior.get("refund_of_id") != null || amount.signum() == 0
                || amount.compareTo(Database.money(prior, "amount").subtract(returned)) > 0) {
            throw Problem.conflict("Jumlah refund melampaui pembayaran yang dapat dikembalikan.");
        }
        String method = (String) prior.get("method");
        Long session = "CASH".equals(method) ? openSession(user) : null;
        String reference = "TRANSFER".equals(method) ? fields.text("reference", 120) : null;
        long id = db.insert("""
            INSERT INTO payments(invoice_id,cash_session_id,recorded_by,refund_of_id,request_id,method,amount,external_reference)
            VALUES (?,?,?,?,?,?,?,?)
            """, invoice, session, user.id(), original, fields.requestId(), method, amount, reference);
        db.audit(user, "REFUND", "INVOICE", invoice);
        return id;
    }

    long cashOpen(Operator user, Fields fields) {
        user.require("OWNER", "CASHIER");
        long id = db.insert("INSERT INTO cash_sessions(cashier_id,opening_cash) VALUES (?,?)",
            user.id(), fields.money("cash"));
        db.audit(user, "OPEN", "CASH_SESSION", id);
        return id;
    }

    long cashClose(Operator user, Fields fields) {
        user.require("OWNER", "CASHIER");
        long id = openSession(user);
        db.execute("UPDATE cash_sessions SET counted_cash=?,closed_at=UTC_TIMESTAMP(6) WHERE id=?",
            fields.money("cash"), id);
        db.audit(user, "CLOSE", "CASH_SESSION", id);
        return id;
    }

    long cashMovement(Operator user, Fields fields) {
        user.require("OWNER", "CASHIER");
        long id = openSession(user);
        BigDecimal amount = fields.money("amount");
        if (amount.signum() <= 0) {
            throw Problem.input("Jumlah mutasi kas harus positif.");
        }
        long created = db.insert("""
            INSERT INTO cash_movements(session_id,recorded_by,direction,amount,reason) VALUES (?,?,?,?,?)
            """, id, user.id(), fields.selected("direction", "IN", "OUT"), amount, fields.text("reason", 255));
        db.audit(user, "MOVEMENT", "CASH_SESSION", id);
        return created;
    }

    private long openSession(Operator user) {
        return db.rows("SELECT id FROM cash_sessions WHERE open_cashier_id=? FOR UPDATE", user.id()).stream()
            .findFirst().map(row -> Database.number(row, "id"))
            .orElseThrow(() -> Problem.conflict("Buka sesi kas terlebih dahulu."));
    }

    void notifyCustomer(long customer, String key, String title, String message) {
        var row = db.one("SELECT user_id FROM customers WHERE id=?", customer);
        if (row.get("user_id") != null) {
            db.notifyUser(Database.number(row, "user_id"), key, title, message);
        }
    }
}

package com.pandawamotor.backend.operations;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
final class Inventory {
    private final Database db;

    record Balance(long product, long location, int stock, int reserved, BigDecimal cost) {
        int available() {
            return stock - reserved;
        }
    }

    Inventory(Database db) {
        this.db = db;
    }

    long location(Long requested) {
        return Database.number(requested == null
            ? db.one("SELECT id FROM stock_locations WHERE code='UTAMA' AND active")
            : db.one("SELECT id FROM stock_locations WHERE id=? AND active", requested), "id");
    }

    Balance lock(long product, long location) {
        db.execute("""
            INSERT INTO inventory_balances(product_id,location_id) VALUES (?,?)
            ON DUPLICATE KEY UPDATE stock_qty=stock_qty
            """, product, location);
        var row = db.one("""
            SELECT stock_qty,reserved_qty,average_unit_cost FROM inventory_balances
            WHERE product_id=? AND location_id=? FOR UPDATE
            """, product, location);
        return new Balance(product, location, ((Number) row.get("stock_qty")).intValue(),
            ((Number) row.get("reserved_qty")).intValue(), Database.money(row, "average_unit_cost"));
    }

    void reserve(Balance balance, int units) {
        if (units > balance.available()) {
            throw Problem.conflict("Stok tersedia tidak mencukupi.");
        }
        db.execute("UPDATE inventory_balances SET reserved_qty=reserved_qty+? WHERE product_id=? AND location_id=?",
            units, balance.product(), balance.location());
    }

    void release(Balance balance, int units) {
        if (units > balance.reserved()) {
            throw Problem.conflict("Cadangan stok tidak sesuai.");
        }
        db.execute("UPDATE inventory_balances SET reserved_qty=reserved_qty-? WHERE product_id=? AND location_id=?",
            units, balance.product(), balance.location());
    }

    long move(Operator user, Balance prior, int delta, BigDecimal cost, String reason, String event, String note,
            Long receipt, Long order, Long work, Long reversal, String transfer) {
        long stock = (long) prior.stock() + delta;
        if (stock < prior.reserved() || stock > Integer.MAX_VALUE) {
            throw Problem.conflict("Mutasi ini melebihi stok yang tersedia atau kapasitas saldo.");
        }
        BigDecimal average = prior.cost();
        if (delta > 0) {
            average = prior.cost().multiply(BigDecimal.valueOf(prior.stock()))
                .add(cost.multiply(BigDecimal.valueOf(delta))).divide(BigDecimal.valueOf(stock), 2, RoundingMode.HALF_UP);
        }
        db.execute("UPDATE inventory_balances SET stock_qty=?,average_unit_cost=? WHERE product_id=? AND location_id=?",
            stock, average, prior.product(), prior.location());
        return db.insert("""
            INSERT INTO stock_movements(product_id,location_id,actor_id,receipt_item_id,order_item_id,
              work_order_item_id,reversal_of_id,transfer_key,event_key,reason,quantity_delta,unit_cost,notes)
            VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)
            """, prior.product(), prior.location(), user.id(), receipt, order, work, reversal, transfer,
            event, reason, delta, cost, note);
    }

    List<Map<String, Object>> stock(Operator user, String search, int offset) {
        user.require("OWNER", "CASHIER");
        return db.rows("""
            SELECT p.id,p.sku,p.name,l.name AS location,i.location_id,i.stock_qty AS stock,i.reserved_qty AS reserved,
                i.stock_qty-i.reserved_qty AS available,i.minimum_qty AS minimum,
                CASE WHEN ? THEN i.average_unit_cost ELSE NULL END AS average_cost
            FROM inventory_balances i JOIN products p ON p.id=i.product_id
            JOIN stock_locations l ON l.id=i.location_id
            WHERE LOCATE(LOWER(?),LOWER(CONCAT_WS(' ',p.sku,p.name,l.name)))>0
            ORDER BY p.name,p.id,i.location_id LIMIT 200 OFFSET ?
            """, user.manages(), search, offset);
    }

    List<Map<String, Object>> history(Operator user, int offset) {
        user.require("OWNER");
        return db.rows("""
            SELECT m.id,p.name AS product,l.name AS location,m.reason,m.quantity_delta AS quantity,
                m.unit_cost,m.notes,u.username,DATE_FORMAT(CONVERT_TZ(m.created_at,'+00:00','+07:00'),'%Y-%m-%d %H:%i') AS date
            FROM stock_movements m JOIN products p ON p.id=m.product_id JOIN stock_locations l ON l.id=m.location_id
            JOIN users u ON u.id=m.actor_id ORDER BY m.id DESC LIMIT 200 OFFSET ?
            """, offset);
    }

    long adjust(Operator user, Fields fields) {
        user.require("OWNER");
        long product = fields.id("productId");
        long where = location(fields.optionalId("locationId"));
        int delta = fields.count("quantity", -1_000_000, 1_000_000);
        if (delta == 0) {
            throw Problem.input("Jumlah mutasi tidak boleh 0.");
        }
        Balance balance = lock(product, where);
        BigDecimal price = delta > 0 ? fields.money("cost") : balance.cost();
        long id = move(user, balance, delta, price, "ADJUSTMENT", "ADJ-" + fields.requestId(),
            fields.text("reason", 500), null, null, null, null, null);
        db.audit(user, "ADJUST", "STOCK_MOVEMENT", id);
        return id;
    }

    long setMinimum(Operator user, Fields fields) {
        user.require("OWNER");
        long id = fields.id("productId");
        long where = location(fields.optionalId("locationId"));
        lock(id, where);
        db.execute("UPDATE inventory_balances SET minimum_qty=? WHERE product_id=? AND location_id=?",
            fields.count("minimum", 0, 1_000_000), id, where);
        db.audit(user, "MINIMUM", "PRODUCT", id);
        return id;
    }

    long saveLocation(Operator user, Fields fields) {
        user.require("OWNER");
        long id = db.insert("INSERT INTO stock_locations(code,name) VALUES (?,?)",
            fields.text("code", 32), fields.text("name", 100));
        db.audit(user, "CREATE", "STOCK_LOCATION", id);
        return id;
    }

    long transfer(Operator user, Fields fields) {
        user.require("OWNER");
        long product = fields.id("productId");
        long from = location(fields.optionalId("fromId"));
        long to = location(fields.id("toId"));
        if (from == to) {
            throw Problem.input("Pilih lokasi tujuan yang berbeda.");
        }
        Balance first = lock(product, Math.min(from, to));
        Balance second = lock(product, Math.max(from, to));
        Balance source = first.location() == from ? first : second;
        Balance destination = first.location() == to ? first : second;
        int quantity = fields.count("quantity", 1, 1_000_000);
        String key = fields.requestId();
        String note = fields.optional("reason", 500);
        long id = move(user, source, -quantity, source.cost(), "TRANSFER_OUT", "OUT-" + key,
            note, null, null, null, null, key);
        move(user, destination, quantity, source.cost(), "TRANSFER_IN", "IN-" + key,
            note, null, null, null, null, key);
        db.audit(user, "TRANSFER", "STOCK_MOVEMENT", id);
        return id;
    }

    long supplier(Operator user, Fields fields) {
        user.require("OWNER");
        Long id = fields.optionalId("id");
        String name = fields.text("name", 150);
        String contact = fields.optional("contact", 150);
        String phone = fields.optional("phone", 32);
        String email = fields.optional("email", 254);
        String address = fields.optional("address", 500);
        if (id == null) {
            id = db.insert("""
                INSERT INTO suppliers(supplier_code,name,contact_name,phone,email,address_text) VALUES (?,?,?,?,?,?)
                """, Database.document("SUP"), name, contact, phone, email, address);
        } else {
            db.one("SELECT id FROM suppliers WHERE id=? FOR UPDATE", id);
            db.execute("UPDATE suppliers SET name=?,contact_name=?,phone=?,email=?,address_text=? WHERE id=?",
                name, contact, phone, email, address, id);
        }
        db.audit(user, "SAVE", "SUPPLIER", id);
        return id;
    }

    long purchase(Operator user, Fields fields) {
        user.require("OWNER");
        long supplier = fields.id("supplierId");
        db.one("SELECT id FROM suppliers WHERE id=? AND active", supplier);
        long id = db.insert("INSERT INTO purchases(supplier_id,created_by,purchase_number) VALUES (?,?,?)",
            supplier, user.id(), Database.document("PO"));
        var seen = new HashSet<Long>();
        for (Fields line : fields.lines("items")) {
            long product = line.id("productId");
            if (!seen.add(product)) {
                throw Problem.input("Produk pada purchase order harus unik.");
            }
            db.one("SELECT id FROM products WHERE id=? AND active", product);
            db.insert("INSERT INTO purchase_items(purchase_id,product_id,ordered_qty,unit_cost) VALUES (?,?,?,?)",
                id, product, line.count("quantity", 1, 1_000_000), line.money("cost"));
        }
        db.audit(user, "CREATE", "PURCHASE", id);
        return id;
    }

    long purchaseState(Operator user, Fields fields) {
        user.require("OWNER");
        long id = fields.id("id");
        var purchase = db.one("SELECT status FROM purchases WHERE id=? FOR UPDATE", id);
        String previous = (String) purchase.get("status");
        String next = fields.selected("status", "ORDERED", "CANCELLED");
        if (!("DRAFT".equals(previous) || "CANCELLED".equals(next) && "ORDERED".equals(previous))) {
            throw Problem.conflict("Status purchase order tidak mengizinkan perubahan ini.");
        }
        db.execute("UPDATE purchases SET status=? WHERE id=?", next, id);
        db.audit(user, next, "PURCHASE", id);
        return id;
    }

    long receive(Operator user, Fields fields) {
        user.require("OWNER");
        long purchase = fields.id("id");
        String status = (String) db.one("SELECT status FROM purchases WHERE id=? FOR UPDATE", purchase).get("status");
        if (!List.of("ORDERED", "PARTIALLY_RECEIVED").contains(status)) {
            throw Problem.conflict("Purchase order belum dipesan atau sudah ditutup.");
        }
        long where = location(fields.optionalId("locationId"));
        long receipt = db.insert("INSERT INTO purchase_receipts(purchase_id,received_by,request_id) VALUES (?,?,?)",
            purchase, user.id(), fields.requestId());
        record Line(long item, long product, int units, BigDecimal cost) {}
        List<Line> lines = new ArrayList<>();
        var seen = new HashSet<Long>();
        for (Fields line : fields.lines("items")) {
            long item = line.id("purchaseItemId");
            if (!seen.add(item)) {
                throw Problem.input("Baris penerimaan harus unik.");
            }
            var row = db.one("""
                SELECT i.product_id,i.unit_cost,i.ordered_qty-COALESCE(
                    (SELECT SUM(r.received_qty) FROM purchase_receipt_items r WHERE r.purchase_item_id=i.id),0) AS remaining
                FROM purchase_items i WHERE i.id=? AND i.purchase_id=?
                """, item, purchase);
            int units = line.count("quantity", 1, 1_000_000);
            if (Database.number(row, "remaining") < units) {
                throw Problem.conflict("Jumlah penerimaan melebihi sisa purchase order.");
            }
            lines.add(new Line(item, Database.number(row, "product_id"), units, Database.money(row, "unit_cost")));
        }
        lines.sort(Comparator.comparingLong(Line::product));
        for (Line line : lines) {
            long reference = db.insert("""
                INSERT INTO purchase_receipt_items(purchase_id,receipt_id,purchase_item_id,location_id,received_qty)
                VALUES (?,?,?,?,?)
                """, purchase, receipt, line.item(), where, line.units());
            move(user, lock(line.product(), where), line.units(), line.cost(), "RECEIVING",
                "RECEIVE-" + reference, null, reference, null, null, null, null);
        }
        long unfinished = db.count("""
            SELECT COUNT(*) FROM purchase_items i WHERE i.purchase_id=? AND i.ordered_qty >
              COALESCE((SELECT SUM(r.received_qty) FROM purchase_receipt_items r WHERE r.purchase_item_id=i.id),0)
            """, purchase);
        db.execute("UPDATE purchases SET status=? WHERE id=?",
            unfinished == 0 ? "RECEIVED" : "PARTIALLY_RECEIVED", purchase);
        db.audit(user, "RECEIVE", "PURCHASE", purchase);
        return receipt;
    }
}

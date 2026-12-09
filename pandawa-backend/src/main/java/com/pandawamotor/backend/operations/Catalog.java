package com.pandawamotor.backend.operations;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
final class Catalog {
    private final Database db;
    private final Accounts accounts;

    Catalog(Database db, Accounts accounts) {
        this.db = db;
        this.accounts = accounts;
    }

    List<Map<String, Object>> products(Operator actor, String search, int offset) {
        return db.rows("""
            SELECT p.id,p.sku,p.barcode,p.name,p.description,p.category_id,c.name AS category,p.brand_id,
                b.name AS brand,p.selling_price AS price,p.active,
                COALESCE(SUM(i.stock_qty-i.reserved_qty),0) AS available,
                (SELECT GROUP_CONCAT(CONCAT(pc.make,' ',pc.model,' ',pc.year_from,'–',pc.year_to) SEPARATOR '; ')
                 FROM product_compatibilities pc WHERE pc.product_id=p.id) AS compatibility
            FROM products p JOIN categories c ON c.id=p.category_id LEFT JOIN brands b ON b.id=p.brand_id
            LEFT JOIN inventory_balances i ON i.product_id=p.id
            WHERE (p.active OR ?) AND LOCATE(LOWER(?),LOWER(CONCAT_WS(' ',p.sku,p.barcode,p.name,c.name,b.name))) > 0
            GROUP BY p.id,c.name,b.name ORDER BY p.name,p.id LIMIT 200 OFFSET ?
            """, actor.manages(), search, offset);
    }

    long product(Operator actor, Fields fields) {
        actor.require("OWNER");
        Long id = fields.optionalId("id");
        var category = fields.id("categoryId");
        var brand = fields.optionalId("brandId");
        if (id == null) {
            id = db.insert("""
                INSERT INTO products(category_id,brand_id,sku,barcode,name,description,selling_price)
                VALUES (?,?,?,?,?,?,?)
                """, category, brand, sku(fields), fields.optional("barcode", 64), fields.text("name", 150),
                fields.optional("description", 2000), fields.money("price"));
        } else {
            db.one("SELECT id FROM products WHERE id=? FOR UPDATE", id);
            db.execute("""
                UPDATE products SET category_id=?,brand_id=?,sku=?,barcode=?,name=?,description=?,selling_price=?
                WHERE id=?
                """, category, brand, sku(fields), fields.optional("barcode", 64), fields.text("name", 150),
                fields.optional("description", 2000), fields.money("price"), id);
        }
        db.audit(actor, "SAVE", "PRODUCT", id);
        return id;
    }

    private static String sku(Fields fields) {
        return fields.text("sku", 64).toUpperCase(Locale.ROOT);
    }

    long productState(Operator actor, Fields fields) {
        actor.require("OWNER");
        long id = fields.id("id");
        if (db.execute("UPDATE products SET active=? WHERE id=?", fields.flag("active"), id) == 0) {
            throw Problem.missing();
        }
        db.audit(actor, fields.flag("active") ? "ENABLE" : "DISABLE", "PRODUCT", id);
        return id;
    }

    long category(Operator actor, Fields fields) {
        actor.require("OWNER");
        String label = fields.text("name", 100);
        String code = fields.text("code", 40).toUpperCase(Locale.ROOT);
        Long id = fields.optionalId("id");
        if (id == null) {
            id = db.insert("INSERT INTO categories(code,name) VALUES (?,?)", code, label);
        } else {
            db.one("SELECT id FROM categories WHERE id=? FOR UPDATE", id);
            db.execute("UPDATE categories SET code=?,name=? WHERE id=?", code, label, id);
        }
        db.audit(actor, "SAVE", "CATEGORY", id);
        return id;
    }

    long brand(Operator actor, Fields fields) {
        actor.require("OWNER");
        Long id = fields.optionalId("id");
        if (id == null) {
            id = db.insert("INSERT INTO brands(name) VALUES (?)", fields.text("name", 100));
        } else {
            db.one("SELECT id FROM brands WHERE id=? FOR UPDATE", id);
            db.execute("UPDATE brands SET name=? WHERE id=?", fields.text("name", 100), id);
        }
        db.audit(actor, "SAVE", "BRAND", id);
        return id;
    }

    long compatibility(Operator actor, Fields fields) {
        actor.require("OWNER");
        long id = fields.id("productId");
        int from = fields.count("yearFrom", 1900, 2200);
        int to = fields.count("yearTo", from, 2200);
        db.insert("INSERT INTO product_compatibilities(product_id,make,model,year_from,year_to) VALUES (?,?,?,?,?)",
            id, fields.text("make", 80), fields.text("model", 80), from, to);
        db.audit(actor, "COMPATIBILITY", "PRODUCT", id);
        return id;
    }

    List<Map<String, Object>> customers(Operator actor, String search, int offset) {
        actor.require("OWNER", "CASHIER", "CUSTOMER");
        Long own = actor.is("CUSTOMER") ? accounts.customerId(actor, null) : null;
        return db.rows("""
            SELECT id,customer_code AS code,full_name AS name,phone,email,active FROM customers
            WHERE (? IS NULL OR id=?) AND LOCATE(LOWER(?),LOWER(CONCAT_WS(' ',customer_code,full_name,phone)))>0
            ORDER BY full_name,id LIMIT 200 OFFSET ?
            """, own, own, search, offset);
    }

    long customer(Operator actor, Fields fields) {
        actor.require("OWNER", "CASHIER", "CUSTOMER");
        Long id = fields.optionalId("id");
        if (actor.is("CUSTOMER")) {
            id = accounts.customerId(actor, id);
        }
        String name = fields.text("name", 150);
        String phone = fields.optional("phone", 32);
        String email = fields.optional("email", 254);
        if (email != null && !email.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+")) {
            throw Problem.input("Alamat email tidak sah.");
        }
        if (id == null) {
            id = db.insert("INSERT INTO customers(customer_code,full_name,phone,email) VALUES (?,?,?,?)",
                Database.document("CUS"), name, phone, email);
        } else {
            db.one("SELECT id FROM customers WHERE id=? AND active FOR UPDATE", id);
            db.execute("UPDATE customers SET full_name=?,phone=?,email=? WHERE id=?", name, phone, email, id);
        }
        db.audit(actor, "SAVE", "CUSTOMER", id);
        return id;
    }

    List<Map<String, Object>> vehicles(Operator actor, String search, int offset) {
        actor.require("OWNER", "CASHIER", "CUSTOMER");
        Long own = actor.is("CUSTOMER") ? accounts.customerId(actor, null) : null;
        return db.rows("""
            SELECT v.id,v.customer_id,c.full_name AS customer,v.plate_number AS plate,v.make,v.model,
                v.model_year AS year,v.odometer_km AS kilometers,v.active
            FROM vehicles v JOIN customers c ON c.id=v.customer_id
            WHERE (? IS NULL OR v.customer_id=?) AND LOCATE(LOWER(?),LOWER(CONCAT_WS(' ',v.plate_number,v.make,v.model,c.full_name)))>0
            ORDER BY v.plate_number,v.id LIMIT 200 OFFSET ?
            """, own, own, search, offset);
    }

    long vehicle(Operator actor, Fields fields) {
        actor.require("OWNER", "CASHIER", "CUSTOMER");
        Long id = fields.optionalId("id");
        long customer = accounts.customerId(actor, fields.optionalId("customerId"));
        String plate = fields.text("plate", 20).replaceAll("\\s+", "").toUpperCase(Locale.ROOT);
        if (!plate.matches("[A-Z0-9-]{3,20}")) {
            throw Problem.input("Nomor polisi tidak sah.");
        }
        int kilometers = fields.count("kilometers", 0, 9_999_999);
        Integer year = fields.optional("year", 4) == null ? null : fields.count("year", 1900, 2200);
        if (id == null) {
            id = db.insert("""
                INSERT INTO vehicles(customer_id,plate_number,make,model,model_year,odometer_km) VALUES (?,?,?,?,?,?)
                """, customer, plate, fields.text("make", 80), fields.text("model", 80), year, kilometers);
        } else {
            db.one("SELECT id FROM vehicles WHERE id=? AND customer_id=? AND active FOR UPDATE", id, customer);
            db.execute("UPDATE vehicles SET plate_number=?,make=?,model=?,model_year=?,odometer_km=? WHERE id=?",
                plate, fields.text("make", 80), fields.text("model", 80), year, kilometers, id);
        }
        db.audit(actor, "SAVE", "VEHICLE", id);
        return id;
    }

    List<Map<String, Object>> addresses(Operator actor, Long requested) {
        actor.require("OWNER", "CASHIER", "CUSTOMER");
        return db.rows("""
            SELECT id,customer_id,label,address_text AS address FROM customer_addresses WHERE customer_id=? ORDER BY id
            """, accounts.customerId(actor, requested));
    }

    long address(Operator actor, Fields fields) {
        actor.require("OWNER", "CASHIER", "CUSTOMER");
        long customer = accounts.customerId(actor, fields.optionalId("customerId"));
        Long id = fields.optionalId("id");
        if (id == null) {
            return db.insert("INSERT INTO customer_addresses(customer_id,label,address_text) VALUES (?,?,?)",
                customer, fields.text("label", 50), fields.text("address", 500));
        }
        db.one("SELECT id FROM customer_addresses WHERE id=? AND customer_id=? FOR UPDATE", id, customer);
        db.execute("UPDATE customer_addresses SET label=?,address_text=? WHERE id=?",
            fields.text("label", 50), fields.text("address", 500), id);
        return id;
    }
}

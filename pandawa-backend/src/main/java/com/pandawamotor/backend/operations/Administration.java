package com.pandawamotor.backend.operations;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.springframework.stereotype.Component;

@Component
final class Administration {
    private final Database db;
    private final Workshop workshop;

    Administration(Database db, Workshop workshop) {
        this.db = db;
        this.workshop = workshop;
    }

    long profile(Operator user, Fields fields) {
        user.require("OWNER");
        long id = profileId();
        String logo = uploadIfProvided(user, fields);
        db.execute("""
            UPDATE company_profiles SET brand_name=?,tagline=?,about_description=?,office_address=?,city=?,postal_code=?,
              logo_key=COALESCE(?,logo_key) WHERE id=?
            """, fields.text("brand", 120), fields.optional("tagline", 200), fields.optional("description", 5000),
            fields.text("address", 255), fields.optional("city", 100), fields.optional("postalCode", 16), logo, id);
        db.audit(user, "SAVE", "COMPANY_PROFILE", id);
        return id;
    }

    long contact(Operator user, Fields fields) {
        user.require("OWNER");
        long profile = profileId();
        Long id = fields.optionalId("id");
        String kind = fields.selected("type", "PHONE", "WHATSAPP", "EMAIL", "INSTAGRAM");
        String value = fields.text("value", 254);
        String label = fields.text("label", 100);
        if (id == null) {
            id = db.insert("""
                INSERT INTO company_contacts(company_id,contact_type,contact_value,display_label,is_public) VALUES (?,?,?,?,?)
                """, profile, kind, value, label, fields.flag("public"));
        } else {
            db.one("SELECT id FROM company_contacts WHERE id=? AND company_id=? FOR UPDATE", id, profile);
            db.execute("UPDATE company_contacts SET contact_type=?,contact_value=?,display_label=?,is_public=? WHERE id=?",
                kind, value, label, fields.flag("public"), id);
        }
        db.audit(user, "SAVE", "COMPANY_CONTACT", id);
        return id;
    }

    long client(Operator user, Fields fields) {
        user.require("OWNER");
        long profile = profileId();
        Long id = fields.optionalId("id");
        String name = fields.text("name", 180);
        if (id == null) {
            id = db.insert("INSERT INTO company_clients(company_id,client_name,client_category,active) VALUES (?,?,?,?)",
                profile, name, fields.optional("category", 80), fields.flag("active"));
        } else {
            db.one("SELECT id FROM company_clients WHERE id=? AND company_id=? FOR UPDATE", id, profile);
            db.execute("UPDATE company_clients SET client_name=?,client_category=?,active=? WHERE id=?",
                name, fields.optional("category", 80), fields.flag("active"), id);
        }
        db.audit(user, "SAVE", "COMPANY_CLIENT", id);
        return id;
    }

    long legal(Operator user, Fields fields) {
        user.require("OWNER");
        Long id = fields.optionalId("id");
        long profile = profileId();
        String type = fields.text("type", 80);
        String number = fields.text("number", 120);
        String issuer = fields.optional("issuer", 150);
        String notes = fields.optional("notes", 500);
        if (id == null) {
            id = db.insert("""
                INSERT INTO company_legal_documents(company_id,document_type,document_number,issuer,notes) VALUES (?,?,?,?,?)
                """, profile, type, number, issuer, notes);
        } else {
            db.one("SELECT id FROM company_legal_documents WHERE id=? AND company_id=? FOR UPDATE", id, profile);
            db.execute("UPDATE company_legal_documents SET document_type=?,document_number=?,issuer=?,notes=? WHERE id=?",
                type, number, issuer, notes, id);
        }
        db.audit(user, "SAVE", "COMPANY_LEGAL", id);
        return id;
    }

    long gallery(Operator user, Fields fields) {
        user.require("OWNER");
        Long id = fields.optionalId("id");
        long profile = profileId();
        String image = uploadIfProvided(user, fields);
        String title = fields.text("title", 150);
        String description = fields.optional("description", 500);
        String category = fields.optional("category", 80);
        boolean active = fields.flag("active");
        int position = fields.count("position", 0, 10000);
        if (id == null) {
            if (image == null) {
                throw Problem.input("Pilih foto galeri.");
            }
            id = db.insert("""
                INSERT INTO company_gallery(company_id,image_key,title,description,category,active,display_order)
                VALUES (?,?,?,?,?,?,?)
                """, profile, image, title, description, category, active, position);
        } else {
            db.one("SELECT id FROM company_gallery WHERE id=? AND company_id=? FOR UPDATE", id, profile);
            db.execute("""
                UPDATE company_gallery SET image_key=COALESCE(?,image_key),title=?,description=?,category=?,
                    active=?,display_order=? WHERE id=?
                """, image, title, description, category, active, position, id);
        }
        db.audit(user, "SAVE", "COMPANY_GALLERY", id);
        return id;
    }

    long workPhoto(Operator user, Fields fields) {
        user.require("OWNER", "CASHIER", "MECHANIC");
        long work = fields.id("id");
        workshop.workLock(user, work);
        String key = uploadIfProvided(user, fields);
        if (key == null) {
            throw Problem.input("Pilih foto kendaraan.");
        }
        long id = db.insert("INSERT INTO work_order_media(work_order_id,media_key,caption) VALUES (?,?,?)",
            work, key, fields.optional("caption", 255));
        db.audit(user, "PHOTO", "WORK_ORDER", work);
        return id;
    }

    long productPhoto(Operator user, Fields fields) {
        user.require("OWNER");
        long product = fields.id("id");
        db.one("SELECT id FROM products WHERE id=? FOR UPDATE", product);
        String key = uploadIfProvided(user, fields);
        if (key == null) {
            throw Problem.input("Pilih foto produk.");
        }
        return db.insert("INSERT INTO product_images(product_id,image_key) VALUES (?,?)", product, key);
    }

    Map<String, Object> media(Operator user, String key) {
        if (!key.matches("[a-f0-9-]{36}")) {
            throw Problem.missing();
        }
        if (db.count("""
                SELECT (SELECT COUNT(*) FROM company_profiles WHERE logo_key=?) +
                       (SELECT COUNT(*) FROM company_gallery WHERE image_key=? AND (active OR ?)) +
                       (SELECT COUNT(*) FROM product_images i JOIN products p ON p.id=i.product_id
                            WHERE i.image_key=? AND (p.active OR ?))
                """, key, key, user.manages(), key, user.manages()) == 0) {
            var work = db.one("SELECT work_order_id FROM work_order_media WHERE media_key=?", key);
            workshop.work(user, Database.number(work, "work_order_id"));
        }
        return db.one("SELECT mime,contents FROM media_assets WHERE id=?", key);
    }

    private String uploadIfProvided(Operator user, Fields fields) {
        String payload = fields.optional("image", 2_796_208);
        if (payload == null) {
            return null;
        }
        byte[] contents;
        try {
            contents = Base64.getDecoder().decode(payload);
        } catch (IllegalArgumentException error) {
            throw Problem.input("Foto tidak terbaca.");
        }
        if (contents.length > 2 * 1024 * 1024) {
            throw Problem.input("Ukuran foto maksimal 2 MB.");
        }
        String mime;
        try (var stream = ImageIO.createImageInputStream(new ByteArrayInputStream(contents))) {
            var readers = ImageIO.getImageReaders(stream);
            if (!readers.hasNext()) {
                throw Problem.input("Gunakan foto PNG atau JPEG.");
            }
            var reader = readers.next();
            try {
                reader.setInput(stream);
                mime = switch (reader.getFormatName().toUpperCase(java.util.Locale.ROOT)) {
                    case "PNG" -> "image/png";
                    case "JPEG" -> "image/jpeg";
                    default -> throw Problem.input("Gunakan foto PNG atau JPEG.");
                };
                if (reader.getWidth(0) > 5000 || reader.getHeight(0) > 5000) {
                    throw Problem.input("Dimensi foto maksimal 5000 × 5000 piksel.");
                }
            } finally {
                reader.dispose();
            }
        } catch (IOException error) {
            throw Problem.input("Foto tidak terbaca.");
        }
        String id = UUID.randomUUID().toString();
        db.execute("INSERT INTO media_assets(id,mime,contents,created_by) VALUES (?,?,?,?)", id, mime, contents, user.id());
        return id;
    }

    long expense(Operator user, Fields fields) {
        user.require("OWNER");
        BigDecimal amount = fields.money("amount");
        if (amount.signum() == 0) {
            throw Problem.input("Pengeluaran harus lebih dari nol.");
        }
        LocalDate date = fields.date("date");
        long id = db.insert("""
            INSERT INTO expenses(recorded_by,category,description,amount,occurred_at) VALUES (?,?,?,?,?)
            """, user.id(), fields.text("category", 80), fields.text("description", 500), amount,
            Database.utc(date.atStartOfDay()));
        db.audit(user, "CREATE", "EXPENSE", id);
        return id;
    }

    long voidExpense(Operator user, Fields fields) {
        user.require("OWNER");
        long id = fields.id("id");
        if (db.execute("UPDATE expenses SET voided_at=UTC_TIMESTAMP(6) WHERE id=? AND voided_at IS NULL", id) == 0) {
            throw Problem.conflict("Pengeluaran tidak tersedia atau sudah dibatalkan.");
        }
        db.audit(user, "VOID", "EXPENSE", id);
        return id;
    }

    long notification(Operator user, Fields fields) {
        long id = fields.id("id");
        if (db.execute("UPDATE notifications SET read_at=COALESCE(read_at,UTC_TIMESTAMP(6)) WHERE id=? AND user_id=?",
                id, user.id()) == 0) {
            throw Problem.missing();
        }
        return id;
    }

    private long profileId() {
        return Database.number(db.one("SELECT id FROM company_profiles WHERE profile_key='MAIN'"), "id");
    }
}

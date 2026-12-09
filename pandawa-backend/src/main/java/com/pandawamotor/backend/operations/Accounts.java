package com.pandawamotor.backend.operations;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class Accounts {
    private final Database db;
    private final String setupKey;
    private final boolean demo;
    private final SecureRandom random = new SecureRandom();
    private final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder(11);
    private final String dummyHash = passwords.encode("Placeholder for uniform password verification");

    Accounts(Database db, @Value("${PANDAWA_BOOTSTRAP_KEY:}") String setupKey,
            @Value("${PANDAWA_DEMO_DATA:false}") boolean demo) {
        this.db = db;
        this.setupKey = setupKey;
        this.demo = demo;
    }

    Map<String, Object> setupState() {
        return Map.of("setupRequired", !hasAdministrator(), "setupEnabled", !setupKey.isBlank(), "demo", demo);
    }

    @Transactional
    public Map<String, Object> setup(Fields fields) {
        String submitted = fields.text("setupKey", 128);
        if (setupKey.isBlank() || !MessageDigest.isEqual(
                setupKey.getBytes(StandardCharsets.UTF_8), submitted.getBytes(StandardCharsets.UTF_8))) {
            throw Problem.forbidden();
        }
        db.one("SELECT id FROM company_profiles WHERE profile_key='MAIN' FOR UPDATE");
        if (hasAdministrator()) {
            throw Problem.conflict("Administrator sudah dibuat. Masuk dengan akun yang tersedia.");
        }
        String user = username(fields);
        long role = Database.number(db.one("SELECT id FROM roles WHERE code='SUPER_ADMIN'"), "id");
        long id = db.insert("INSERT INTO users(role_id,username,password_hash) VALUES (?,?,?)",
            role, user, hashPassword(fields));
        var actor = new Operator(id, user, "SUPER_ADMIN");
        if (demo) {
            new DemoData(db).populate(actor, fields.password("password"), passwords);
        }
        db.audit(actor, "SETUP", "USER", id);
        return newSession(actor);
    }

    @Transactional
    public Map<String, Object> login(Fields fields) {
        String user = username(fields);
        String supplied = fields.password("password");
        var rows = db.rows("""
            SELECT u.id, u.username, u.password_hash, u.active, r.code AS role
            FROM users u JOIN roles r ON u.role_id=r.id WHERE u.username=?
            """, user);
        var account = rows.isEmpty() ? Map.<String, Object>of() : rows.getFirst();
        String hash = (String) account.getOrDefault("password_hash", dummyHash);
        if (!passwords.matches(supplied, hash) || !Boolean.TRUE.equals(account.get("active"))) {
            throw Problem.unauthorized();
        }
        return newSession(operator(account));
    }

    public Optional<Operator> session(String token) {
        if (token == null || !token.matches("[0-9a-f]{64}")) {
            return Optional.empty();
        }
        return db.rows("""
            SELECT u.id, u.username, r.code AS role FROM user_sessions s
            JOIN users u ON s.user_id=u.id JOIN roles r ON u.role_id=r.id
            WHERE s.token_hash=? AND s.expires_at > UTC_TIMESTAMP(6) AND u.active
            """, digest(token)).stream().findFirst().map(this::operator);
    }

    void logout(String token) {
        db.execute("DELETE FROM user_sessions WHERE token_hash=?", digest(token));
    }

    long create(Operator actor, Fields fields) {
        actor.require("OWNER");
        String code = fields.selected("role", "OWNER", "CASHIER", "MECHANIC", "CUSTOMER");
        if ("OWNER".equals(code) && !actor.is("SUPER_ADMIN")) {
            throw Problem.forbidden();
        }
        long role = Database.number(db.one("SELECT id FROM roles WHERE code=?", code), "id");
        long id = db.insert("INSERT INTO users(role_id,username,password_hash) VALUES (?,?,?)",
            role, username(fields), hashPassword(fields));
        String name = fields.text("name", 150);
        if ("CUSTOMER".equals(code)) {
            db.insert("INSERT INTO customers(user_id,customer_code,full_name) VALUES (?,?,?)",
                id, Database.document("CUS"), name);
        } else {
            db.insert("INSERT INTO employees(user_id,employee_code,full_name,specialties) VALUES (?,?,?,?)",
                id, Database.document("EMP"), name, fields.optional("specialties", 255));
        }
        db.audit(actor, "CREATE", "USER", id);
        return id;
    }

    long deactivate(Operator actor, Fields fields) {
        actor.require("OWNER");
        long id = fields.id("id");
        var user = db.one("""
            SELECT u.id, r.code AS role FROM users u JOIN roles r ON r.id=u.role_id WHERE u.id=? FOR UPDATE
            """, id);
        if (id == actor.id() || "SUPER_ADMIN".equals(user.get("role"))
                || !actor.is("SUPER_ADMIN") && "OWNER".equals(user.get("role"))) {
            throw Problem.forbidden();
        }
        db.execute("UPDATE users SET active=? WHERE id=?", fields.flag("active"), id);
        db.execute("DELETE FROM user_sessions WHERE user_id=?", id);
        db.audit(actor, fields.flag("active") ? "ENABLE" : "DISABLE", "USER", id);
        return id;
    }

    long changePassword(Operator actor, Fields fields) {
        var user = db.one("SELECT password_hash FROM users WHERE id=? FOR UPDATE", actor.id());
        if (!passwords.matches(fields.password("oldPassword"), (String) user.get("password_hash"))) {
            throw Problem.unauthorized();
        }
        db.execute("UPDATE users SET password_hash=? WHERE id=?", hashPassword(fields), actor.id());
        db.execute("DELETE FROM user_sessions WHERE user_id=?", actor.id());
        db.audit(actor, "PASSWORD_CHANGE", "USER", actor.id());
        return actor.id();
    }

    long customerId(Operator actor, Long requested) {
        if (!actor.is("CUSTOMER")) {
            if (requested == null) {
                throw Problem.input("Pilih pelanggan.");
            }
            db.one("SELECT id FROM customers WHERE id=? AND active", requested);
            return requested;
        }
        long owner = Database.number(db.one("SELECT id FROM customers WHERE user_id=? AND active", actor.id()), "id");
        if (requested != null && requested != owner) {
            throw Problem.forbidden();
        }
        return owner;
    }

    List<Map<String, Object>> users(Operator actor) {
        actor.require("OWNER");
        return db.rows("""
            SELECT u.id,u.username,r.code AS role,u.active,
                COALESCE(e.full_name,c.full_name,u.username) AS name
            FROM users u JOIN roles r ON r.id=u.role_id
            LEFT JOIN employees e ON e.user_id=u.id LEFT JOIN customers c ON c.user_id=u.id
            ORDER BY u.id DESC LIMIT 200
            """);
    }

    private Map<String, Object> newSession(Operator actor) {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = HexFormat.of().formatHex(bytes);
        db.execute("DELETE FROM user_sessions WHERE expires_at <= UTC_TIMESTAMP(6)");
        db.execute("""
            INSERT INTO user_sessions(token_hash,user_id,expires_at)
            VALUES (?,?,DATE_ADD(UTC_TIMESTAMP(6), INTERVAL 12 HOUR))
            """, digest(token), actor.id());
        db.audit(actor, "LOGIN", "USER", actor.id());
        return Map.of("token", token, "user", actor, "demo", demo);
    }

    private boolean hasAdministrator() {
        return db.count("SELECT COUNT(*) FROM users u JOIN roles r ON r.id=u.role_id WHERE r.code='SUPER_ADMIN'") > 0;
    }

    private String hashPassword(Fields fields) {
        String password = fields.password("password");
        if (password.length() < 10 || password.isBlank()) {
            throw Problem.input("Gunakan kata sandi minimal 10 karakter.");
        }
        return passwords.encode(password);
    }

    private String username(Fields fields) {
        String normalized = fields.text("username", 80).toLowerCase(Locale.ROOT);
        if (!normalized.matches("[a-z0-9][a-z0-9._-]{2,79}")) {
            throw Problem.input("Nama pengguna minimal 3 karakter. Gunakan huruf, angka, titik, garis bawah atau tanda hubung.");
        }
        return normalized;
    }

    private Operator operator(Map<String, Object> row) {
        return new Operator(Database.number(row, "id"), (String) row.get("username"), (String) row.get("role"));
    }

    static String digest(String text) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException(error);
        }
    }
}

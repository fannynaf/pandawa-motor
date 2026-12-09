package com.pandawamotor.backend.operations;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
final class Workshop {
    private final Database db;
    private final Accounts accounts;
    private final Inventory inventory;
    private final Sales sales;

    Workshop(Database db, Accounts accounts, Inventory inventory, Sales sales) {
        this.db = db;
        this.accounts = accounts;
        this.inventory = inventory;
        this.sales = sales;
    }

    List<Map<String, Object>> services(Operator user) {
        return db.rows("""
            SELECT s.id,s.service_code AS code,s.name,s.description,s.base_price AS price,
                s.duration_minutes AS duration,s.required_mechanics AS mechanics,s.active
            FROM service_packages s WHERE s.active OR ? ORDER BY s.name,s.id
            """, user.manages());
    }

    long service(Operator user, Fields fields) {
        user.require("OWNER");
        long category = Database.number(db.one("SELECT id FROM service_categories WHERE code='VEHICLE'"), "id");
        Long id = fields.optionalId("id");
        String code = fields.text("code", 40);
        String name = fields.text("name", 150);
        String description = fields.optional("description", 500);
        BigDecimal base = fields.optionalMoney("price");
        Integer duration = fields.optional("duration", 5) == null ? null : fields.count("duration", 1, 1440);
        int mechanics = fields.count("mechanics", 1, 3);
        if (id == null) {
            id = db.insert("""
                INSERT INTO service_packages(category_id,service_code,name,description,base_price,duration_minutes,required_mechanics)
                VALUES (?,?,?,?,?,?,?)
                """, category, code, name, description, base, duration, mechanics);
        } else {
            db.one("SELECT id FROM service_packages WHERE id=? FOR UPDATE", id);
            db.execute("""
                UPDATE service_packages SET service_code=?,name=?,description=?,base_price=?,duration_minutes=?,required_mechanics=?
                WHERE id=?
                """, code, name, description, base, duration, mechanics, id);
        }
        db.audit(user, "SAVE", "SERVICE", id);
        return id;
    }

    long bay(Operator user, Fields fields) {
        user.require("OWNER");
        long id = db.insert("INSERT INTO workshop_bays(code,name) VALUES (?,?)",
            fields.text("code", 32), fields.text("name", 100));
        db.audit(user, "CREATE", "BAY", id);
        return id;
    }

    long shift(Operator user, Fields fields) {
        user.require("OWNER");
        long mechanic = fields.id("mechanicId");
        lockMechanic(mechanic);
        var start = Database.utc(fields.dateTime("start"));
        var end = Database.utc(fields.dateTime("end"));
        validateWindow(start, end);
        if (db.count("""
                SELECT COUNT(*) FROM mechanic_schedules WHERE employee_id=? AND starts_at < ? AND ends_at > ?
                """, mechanic, end, start) != 0) {
            throw Problem.conflict("Jadwal mekanik bertabrakan dengan shift terdaftar.");
        }
        long id = db.insert("INSERT INTO mechanic_schedules(employee_id,starts_at,ends_at) VALUES (?,?,?)",
            mechanic, start, end);
        db.audit(user, "SHIFT", "EMPLOYEE", mechanic);
        return id;
    }

    long booking(Operator user, Fields fields) {
        user.require("OWNER", "CASHIER", "CUSTOMER");
        long customer = accounts.customerId(user, fields.optionalId("customerId"));
        long vehicle = fields.id("vehicleId");
        db.one("SELECT id FROM vehicles WHERE id=? AND customer_id=? AND active", vehicle, customer);
        long service = fields.id("serviceId");
        var listed = db.one("SELECT base_price,duration_minutes FROM service_packages WHERE id=? AND active", service);
        var start = Database.utc(fields.dateTime("start"));
        if (!start.isAfter(LocalDateTime.now(ZoneOffset.UTC).minusMinutes(1))) {
            throw Problem.input("Pilih waktu booking yang akan datang.");
        }
        int duration = fields.optional("minutes", 5) != null
            ? fields.count("minutes", 5, 1440)
            : listed.get("duration_minutes") == null ? 60 : ((Number) listed.get("duration_minutes")).intValue();
        long id = db.insert("""
            INSERT INTO bookings(customer_id,vehicle_id,created_by,booking_number,request_id,starts_at,ends_at,complaint,estimated_cost)
            VALUES (?,?,?,?,?,?,?,?,?)
            """, customer, vehicle, user.id(), Database.document("BKG"), fields.requestId(), start,
            start.plusMinutes(duration), fields.text("complaint", 1200), listed.get("base_price"));
        db.execute("INSERT INTO booking_services(booking_id,service_id) VALUES (?,?)", id, service);
        db.audit(user, "REQUEST", "BOOKING", id);
        return id;
    }

    long bookingState(Operator user, Fields fields) {
        user.require("OWNER", "CASHIER", "CUSTOMER");
        long id = fields.id("id");
        var booking = bookingLock(id);
        long customer = Database.number(booking, "customer_id");
        String previous = (String) booking.get("status");
        String status = fields.selected("status", "CONFIRMED", "CANCELLED", "NO_SHOW");
        if (user.is("CUSTOMER")) {
            accounts.customerId(user, customer);
            if (!"CANCELLED".equals(status)) {
                throw Problem.forbidden();
            }
        }
        if (!List.of("PENDING", "CONFIRMED").contains(previous)
                || "NO_SHOW".equals(status) && !"CONFIRMED".equals(previous)) {
            throw Problem.conflict("Status booking tidak mengizinkan perubahan ini.");
        }
        if ("CONFIRMED".equals(status)) {
            confirm(fields, booking, id);
        } else {
            db.execute("UPDATE bookings SET status=? WHERE id=?", status, id);
        }
        db.audit(user, status, "BOOKING", id);
        sales.notifyCustomer(customer, "BOOKING-" + id + "-" + status,
            "Booking servis diperbarui", "Status booking Anda kini " + status + ".");
        return id;
    }

    private void confirm(Fields fields, Map<String, Object> booking, long id) {
        long vehicle = Database.number(booking, "vehicle_id");
        long bay = fields.id("bayId");
        var mechanics = new ArrayList<Long>();
        mechanics.add(fields.id("mechanicId"));
        for (String key : List.of("secondMechanicId", "thirdMechanicId")) {
            Long additional = fields.optionalId(key);
            if (additional != null) {
                mechanics.add(additional);
            }
        }
        long required = db.count("""
            SELECT COALESCE(MAX(s.required_mechanics),1) FROM booking_services b
            JOIN service_packages s ON s.id=b.service_id WHERE b.booking_id=?
            """, id);
        if (mechanics.stream().distinct().count() != mechanics.size() || mechanics.size() < required) {
            throw Problem.input("Pilih " + required + " mekanik yang berbeda untuk layanan ini.");
        }
        LocalDateTime start = fields.optional("start", 16) == null
            ? LocalDateTime.parse((String) booking.get("starts_at")) : Database.utc(fields.dateTime("start"));
        LocalDateTime end = fields.optional("end", 16) == null
            ? LocalDateTime.parse((String) booking.get("ends_at")) : Database.utc(fields.dateTime("end"));
        validateWindow(start, end);
        db.one("SELECT id FROM vehicles WHERE id=? AND active FOR UPDATE", vehicle);
        db.one("SELECT id FROM workshop_bays WHERE id=? AND active FOR UPDATE", bay);
        var allMechanics = new java.util.TreeSet<>(mechanics);
        db.rows("SELECT employee_id FROM booking_mechanics WHERE booking_id=?", id)
            .forEach(row -> allMechanics.add(Database.number(row, "employee_id")));
        for (long mechanic : allMechanics) {
            if (mechanics.contains(mechanic)) {
                lockMechanic(mechanic);
            } else {
                db.one("SELECT id FROM employees WHERE id=? FOR UPDATE", mechanic);
            }
        }
        if (db.count("""
                SELECT COUNT(*) FROM bookings WHERE id<>? AND status IN ('CONFIRMED','CHECKED_IN')
                AND (vehicle_id=? OR bay_id=?) AND starts_at<? AND ends_at>?
                """, id, vehicle, bay, end, start) > 0) {
            throw Problem.conflict("Kendaraan atau area servis sudah memiliki booking pada waktu tersebut.");
        }
        for (long mechanic : mechanics) {
            if (db.count("""
                    SELECT COUNT(*) FROM mechanic_schedules WHERE employee_id=? AND starts_at<=? AND ends_at>=?
                    """, mechanic, start, end) == 0
                    || db.count("""
                    SELECT COUNT(*) FROM booking_mechanics m JOIN bookings b ON b.id=m.booking_id
                    WHERE b.id<>? AND m.employee_id=? AND b.status IN ('CONFIRMED','CHECKED_IN')
                    AND b.starts_at<? AND b.ends_at>?
                    """, id, mechanic, end, start) != 0) {
                throw Problem.conflict("Mekanik di luar shift atau sudah dijadwalkan pada waktu tersebut.");
            }
        }
        db.execute("DELETE FROM booking_mechanics WHERE booking_id=?", id);
        for (long mechanic : mechanics) {
            db.execute("INSERT INTO booking_mechanics(booking_id,employee_id) VALUES (?,?)", id, mechanic);
        }
        db.execute("UPDATE bookings SET status='CONFIRMED',bay_id=?,starts_at=?,ends_at=? WHERE id=?",
            bay, start, end, id);
    }

    private void validateWindow(LocalDateTime start, LocalDateTime end) {
        if (!end.isAfter(start) || end.isAfter(start.plusDays(1))) {
            throw Problem.input("Waktu selesai harus setelah waktu mulai dan dalam 24 jam.");
        }
    }

    private Map<String, Object> bookingLock(long id) {
        return db.one("""
            SELECT id,customer_id,vehicle_id,complaint,status,DATE_FORMAT(starts_at,'%Y-%m-%dT%H:%i:%s') AS starts_at,
                DATE_FORMAT(ends_at,'%Y-%m-%dT%H:%i:%s') AS ends_at
            FROM bookings WHERE id=? FOR UPDATE
            """, id);
    }

    private void lockMechanic(long id) {
        db.one("""
            SELECT e.id FROM employees e JOIN users u ON u.id=e.user_id JOIN roles r ON r.id=u.role_id
            WHERE e.id=? AND r.code='MECHANIC' AND e.active AND u.active FOR UPDATE
            """, id);
    }

    long openWork(Operator user, Fields fields) {
        user.require("OWNER", "CASHIER");
        Long bookingId = fields.optionalId("bookingId");
        long customer;
        long vehicle;
        String complaint;
        if (bookingId != null) {
            var booking = bookingLock(bookingId);
            if (!"CONFIRMED".equals(booking.get("status"))) {
                throw Problem.conflict("Konfirmasi booking sebelum check-in.");
            }
            customer = Database.number(booking, "customer_id");
            vehicle = Database.number(booking, "vehicle_id");
            complaint = (String) booking.get("complaint");
        } else {
            customer = accounts.customerId(user, fields.optionalId("customerId"));
            vehicle = fields.id("vehicleId");
            complaint = fields.text("complaint", 1200);
        }
        int kilometers = fields.count("kilometers", 0, 9_999_999);
        db.one("SELECT id FROM vehicles WHERE id=? AND customer_id=? AND active FOR UPDATE", vehicle, customer);
        if (db.count("SELECT COUNT(*) FROM work_orders WHERE vehicle_id=? AND status NOT IN ('COMPLETED','CANCELLED')",
                vehicle) != 0) {
            throw Problem.conflict("Kendaraan ini masih memiliki work order aktif.");
        }
        long id = db.insert("""
            INSERT INTO work_orders(booking_id,customer_id,vehicle_id,opened_by,work_order_number,odometer_km,complaint,intake_notes)
            VALUES (?,?,?,?,?,?,?,?)
            """, bookingId, customer, vehicle, user.id(), Database.document("WO"), kilometers,
            complaint, fields.optional("notes", 2000));
        db.execute("UPDATE vehicles SET odometer_km=GREATEST(odometer_km,?) WHERE id=?", kilometers, vehicle);
        if (bookingId != null) {
            db.execute("UPDATE bookings SET status='CHECKED_IN' WHERE id=?", bookingId);
            db.execute("""
                INSERT INTO work_order_mechanics(work_order_id,employee_id)
                SELECT ?,employee_id FROM booking_mechanics WHERE booking_id=?
                """, id, bookingId);
        }
        Long mechanic = fields.optionalId("mechanicId");
        if (mechanic != null) {
            assign(user, new Fields(Map.of("id", id, "mechanicId", mechanic)));
        }
        history(user, id, null, "OPEN", null);
        db.audit(user, "OPEN", "WORK_ORDER", id);
        return id;
    }

    long assign(Operator user, Fields fields) {
        user.require("OWNER", "CASHIER");
        long work = fields.id("id");
        long mechanic = fields.id("mechanicId");
        var row = workLock(user, work);
        if (List.of("COMPLETED", "CANCELLED").contains(row.get("status"))) {
            throw Problem.conflict("Work order sudah ditutup.");
        }
        lockMechanic(mechanic);
        db.execute("""
            INSERT INTO work_order_mechanics(work_order_id,employee_id) VALUES (?,?)
            ON DUPLICATE KEY UPDATE assigned_at=assigned_at
            """, work, mechanic);
        db.audit(user, "ASSIGN", "WORK_ORDER", work);
        return work;
    }

    long inspect(Operator user, Fields fields) {
        user.require("OWNER", "MECHANIC");
        long id = fields.id("id");
        var row = workLock(user, id);
        if (!List.of("OPEN", "INSPECTION").contains(row.get("status"))) {
            throw Problem.conflict("Pemeriksaan sudah ditutup oleh tahap berikutnya.");
        }
        db.execute("UPDATE work_orders SET diagnosis=?,status='INSPECTION' WHERE id=?",
            fields.text("diagnosis", 4000), id);
        history(user, id, (String) row.get("status"), "INSPECTION", fields.optional("notes", 800));
        return id;
    }

    long estimate(Operator user, Fields fields) {
        user.require("OWNER", "MECHANIC");
        long id = fields.id("id");
        var row = workLock(user, id);
        if (!List.of("INSPECTION", "WAITING_APPROVAL").contains(row.get("status"))) {
            throw Problem.conflict("Lakukan inspeksi sebelum membuat atau merevisi estimasi.");
        }
        db.execute("DELETE FROM work_order_items WHERE work_order_id=?", id);
        BigDecimal total = BigDecimal.ZERO;
        List<Map<String, Object>> details = new ArrayList<>();
        for (Fields line : fields.lines("items")) {
            String kind = line.selected("type", "SERVICE", "PRODUCT");
            long item = line.id("itemId");
            int units = line.count("quantity", 1, 1_000_000);
            boolean part = "PRODUCT".equals(kind);
            var itemRow = part ? db.one("SELECT name,selling_price AS price FROM products WHERE id=? AND active", item)
                : db.one("SELECT name,base_price AS price FROM service_packages WHERE id=? AND active", item);
            BigDecimal price = line.optionalMoney("price");
            if (price == null) {
                price = Database.money(itemRow, "price");
            }
            if (price == null) {
                throw Problem.input("Masukkan harga penawaran untuk " + itemRow.get("name") + ".");
            }
            if (part && !price.equals(Database.money(itemRow, "price")) && !user.manages()) {
                throw Problem.forbidden();
            }
            db.insert("""
                INSERT INTO work_order_items(work_order_id,product_id,service_id,description_snapshot,quantity,unit_price)
                VALUES (?,?,?,?,?,?)
                """, id, part ? item : null, part ? null : item, itemRow.get("name"), units, price);
            details.add(Map.of("type", kind, "itemId", item, "name", itemRow.get("name"), "quantity", units, "price", price));
            total = total.add(price.multiply(BigDecimal.valueOf(units)));
        }
        if (total.compareTo(Fields.MAX_MONEY) > 0) {
            throw Problem.input("Jumlah estimasi melampaui batas tagihan.");
        }
        long version = db.count("SELECT COALESCE(MAX(estimate_version),0)+1 FROM work_order_approvals WHERE work_order_id=?", id);
        db.execute("""
            INSERT INTO work_order_approvals(work_order_id,estimate_version,estimate_total,estimate_lines,recorded_by)
            VALUES (?,?,?,?,?)
            """, id, version, total, db.encode(details), user.id());
        db.execute("UPDATE work_orders SET status='WAITING_APPROVAL' WHERE id=?", id);
        history(user, id, (String) row.get("status"), "WAITING_APPROVAL", null);
        sales.notifyCustomer(Database.number(row, "customer_id"), "ESTIMATE-" + id + "-" + version,
            "Estimasi servis siap", "Estimasi terbaru sudah bisa ditinjau.");
        return id;
    }

    long approval(Operator user, Fields fields) {
        user.require("OWNER", "CASHIER", "CUSTOMER");
        long id = fields.id("id");
        var row = workLock(user, id);
        if (!"WAITING_APPROVAL".equals(row.get("status"))) {
            throw Problem.conflict("Work order tidak sedang menunggu persetujuan.");
        }
        var estimate = db.one("""
            SELECT id,decision,estimate_version FROM work_order_approvals
            WHERE work_order_id=? ORDER BY estimate_version DESC LIMIT 1 FOR UPDATE
            """, id);
        if (!"PENDING".equals(estimate.get("decision")) || fields.count("version", 1, Integer.MAX_VALUE)
                != Database.number(estimate, "estimate_version")) {
            throw Problem.conflict("Estimasi sudah berubah. Muat ulang work order.");
        }
        boolean approved = fields.flag("approved");
        String next = approved ? "APPROVED" : "INSPECTION";
        String notes = fields.optional("notes", 800);
        db.execute("""
            UPDATE work_order_approvals SET decision=?,decision_at=UTC_TIMESTAMP(6),notes=? WHERE id=?
            """, approved ? "APPROVED" : "DECLINED", notes, estimate.get("id"));
        db.execute("UPDATE work_orders SET status=? WHERE id=?", next, id);
        history(user, id, "WAITING_APPROVAL", next, notes);
        return id;
    }

    Map<String, Object> advance(Operator user, Fields fields) {
        user.require("OWNER", "MECHANIC");
        long id = fields.id("id");
        var row = workLock(user, id);
        String previous = (String) row.get("status");
        String next = fields.selected("status", "IN_PROGRESS", "WAITING_PARTS", "QUALITY_CHECK", "COMPLETED", "CANCELLED");
        boolean permitted = switch (next) {
            case "IN_PROGRESS" -> List.of("APPROVED", "WAITING_PARTS", "QUALITY_CHECK").contains(previous);
            case "WAITING_PARTS" -> List.of("APPROVED", "IN_PROGRESS").contains(previous);
            case "QUALITY_CHECK" -> "IN_PROGRESS".equals(previous);
            case "COMPLETED" -> "QUALITY_CHECK".equals(previous);
            case "CANCELLED" -> user.manages() && !List.of("COMPLETED", "CANCELLED").contains(previous);
            default -> false;
        };
        if (!permitted) {
            throw Problem.conflict("Perubahan status work order tidak tersedia pada tahap ini.");
        }
        String notes = List.of("COMPLETED", "CANCELLED").contains(next)
            ? fields.text("notes", 800) : fields.optional("notes", 800);
        if ("IN_PROGRESS".equals(next)) {
            consumeParts(user, id, inventory.location(fields.optionalId("locationId")));
        }
        if ("CANCELLED".equals(next)) {
            reverseParts(user, id, notes);
        }
        db.execute("""
            UPDATE work_orders SET status=?,quality_notes=COALESCE(?,quality_notes),
                completed_at=CASE WHEN ?='COMPLETED' THEN UTC_TIMESTAMP(6) ELSE NULL END WHERE id=?
            """, next, "COMPLETED".equals(next) ? notes : null, next, id);
        if (row.get("booking_id") != null && List.of("COMPLETED", "CANCELLED").contains(next)) {
            db.execute("UPDATE bookings SET status=? WHERE id=?", next, row.get("booking_id"));
        }
        history(user, id, previous, next, notes);
        if ("COMPLETED".equals(next)) {
            BigDecimal total = db.amount("SELECT SUM(quantity*unit_price) FROM work_order_items WHERE work_order_id=?", id);
            long invoice = sales.issue(null, id, Database.number(row, "customer_id"), total);
            sales.notifyCustomer(Database.number(row, "customer_id"), "WO-" + id + "-COMPLETED",
                "Servis selesai", "Pekerjaan kendaraan Anda sudah selesai.");
            return Map.of("id", id, "invoiceId", invoice);
        }
        return Map.of("id", id);
    }

    private void consumeParts(Operator user, long id, long location) {
        var parts = db.rows("""
            SELECT i.id,i.product_id,i.quantity FROM work_order_items i
            WHERE i.work_order_id=? AND i.product_id IS NOT NULL AND NOT EXISTS
                (SELECT 1 FROM stock_movements m WHERE m.work_order_item_id=i.id AND m.reason='WORK_ORDER')
            ORDER BY i.product_id,i.id
            """, id);
        for (var item : parts) {
            long part = Database.number(item, "id");
            var balance = inventory.lock(Database.number(item, "product_id"), location);
            inventory.move(user, balance, -((Number) item.get("quantity")).intValue(), balance.cost(),
                "WORK_ORDER", "WORK-" + part, null, null, null, part, null, null);
        }
    }

    private void reverseParts(Operator user, long id, String note) {
        var movements = db.rows("""
            SELECT m.id,m.product_id,m.location_id,m.quantity_delta,m.unit_cost,m.work_order_item_id
            FROM stock_movements m JOIN work_order_items i ON i.id=m.work_order_item_id
            WHERE i.work_order_id=? AND m.reason='WORK_ORDER' ORDER BY m.product_id,m.location_id,m.id
            """, id);
        for (var movement : movements) {
            long movementId = Database.number(movement, "id");
            long part = Database.number(movement, "work_order_item_id");
            var balance = inventory.lock(Database.number(movement, "product_id"), Database.number(movement, "location_id"));
            inventory.move(user, balance, -((Number) movement.get("quantity_delta")).intValue(),
                Database.money(movement, "unit_cost"), "RETURN", "REV-" + movementId, note,
                null, null, part, movementId, null);
        }
    }

    Map<String, Object> workLock(Operator user, long id) {
        var record = db.one("SELECT * FROM work_orders WHERE id=? FOR UPDATE", id);
        workAccess(user, record);
        return record;
    }

    Map<String, Object> work(Operator user, long id) {
        var record = db.one("SELECT * FROM work_orders WHERE id=?", id);
        workAccess(user, record);
        return record;
    }

    private void workAccess(Operator user, Map<String, Object> record) {
        long id = Database.number(record, "id");
        if (user.is("CUSTOMER")) {
            accounts.customerId(user, Database.number(record, "customer_id"));
        } else if (user.is("MECHANIC") && db.count("""
                SELECT COUNT(*) FROM work_order_mechanics w JOIN employees e ON e.id=w.employee_id
                WHERE w.work_order_id=? AND e.user_id=?
                """, id, user.id()) == 0) {
            throw Problem.forbidden();
        }
    }

    private void history(Operator user, long id, String previous, String status, String notes) {
        db.execute("""
            INSERT INTO work_order_status_history(work_order_id,changed_by,previous_status,status,notes) VALUES (?,?,?,?,?)
            """, id, user.id(), previous, status, notes);
    }
}

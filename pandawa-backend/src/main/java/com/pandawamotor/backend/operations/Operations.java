package com.pandawamotor.backend.operations;

import java.util.Map;
import java.util.TreeMap;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class Operations {
    private final Database db;
    private final Accounts accounts;
    private final Catalog catalog;
    private final Inventory inventory;
    private final Workshop workshop;
    private final Sales sales;
    private final Administration admin;

    Operations(Database db, Accounts accounts, Catalog catalog, Inventory inventory, Workshop workshop,
            Sales sales, Administration admin) {
        this.db = db;
        this.accounts = accounts;
        this.catalog = catalog;
        this.inventory = inventory;
        this.workshop = workshop;
        this.sales = sales;
        this.admin = admin;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Map<String, Object> run(Operator user, String action, Map<String, Object> data) {
        if (user == null) {
            throw Problem.unauthorized();
        }
        var fields = new Fields(data);
        String request = fields.requestId();
        String digest = Accounts.digest(db.encode(new TreeMap<>(data)));
        db.execute("""
            INSERT INTO operation_requests(user_id,request_id,action_code,payload_hash) VALUES (?,?,?,?)
            ON DUPLICATE KEY UPDATE request_id=request_id
            """, user.id(), request, action, digest);
        var prior = db.one("""
            SELECT action_code,payload_hash,result_json FROM operation_requests WHERE user_id=? AND request_id=? FOR UPDATE
            """, user.id(), request);
        if (!action.equals(prior.get("action_code")) || !digest.equals(prior.get("payload_hash"))) {
            throw Problem.conflict("ID permintaan sudah digunakan untuk tindakan lain.");
        }
        if (prior.get("result_json") != null) {
            return db.decode((String) prior.get("result_json"));
        }
        Map<String, Object> result = switch (action) {
            case "checkout" -> sales.checkout(user, fields);
            case "work-advance" -> workshop.advance(user, fields);
            default -> Map.of("id", execute(user, action, fields));
        };
        db.execute("UPDATE operation_requests SET result_json=? WHERE user_id=? AND request_id=?",
            db.encode(result), user.id(), request);
        return result;
    }

    private long execute(Operator user, String action, Fields fields) {
        return switch (action) {
            case "user-save" -> accounts.create(user, fields);
            case "user-state" -> accounts.deactivate(user, fields);
            case "password" -> accounts.changePassword(user, fields);
            case "product-save" -> catalog.product(user, fields);
            case "product-state" -> catalog.productState(user, fields);
            case "product-photo" -> admin.productPhoto(user, fields);
            case "compatibility" -> catalog.compatibility(user, fields);
            case "category-save" -> catalog.category(user, fields);
            case "brand-save" -> catalog.brand(user, fields);
            case "customer-save" -> catalog.customer(user, fields);
            case "vehicle-save" -> catalog.vehicle(user, fields);
            case "address-save" -> catalog.address(user, fields);
            case "stock-adjust" -> inventory.adjust(user, fields);
            case "stock-minimum" -> inventory.setMinimum(user, fields);
            case "location-add" -> inventory.saveLocation(user, fields);
            case "stock-transfer" -> inventory.transfer(user, fields);
            case "supplier-save" -> inventory.supplier(user, fields);
            case "purchase-add" -> inventory.purchase(user, fields);
            case "purchase-state" -> inventory.purchaseState(user, fields);
            case "purchase-receive" -> inventory.receive(user, fields);
            case "order-state" -> sales.orderState(user, fields);
            case "voucher-add" -> sales.voucher(user, fields);
            case "cart-save" -> sales.saveCart(user, fields);
            case "review-add" -> sales.review(user, fields);
            case "payment-add" -> sales.recordPayment(user, fields.id("id"), fields);
            case "refund" -> sales.refund(user, fields);
            case "cash-open" -> sales.cashOpen(user, fields);
            case "cash-close" -> sales.cashClose(user, fields);
            case "cash-movement" -> sales.cashMovement(user, fields);
            case "service-save" -> workshop.service(user, fields);
            case "bay-add" -> workshop.bay(user, fields);
            case "shift-add" -> workshop.shift(user, fields);
            case "booking-add" -> workshop.booking(user, fields);
            case "booking-state" -> workshop.bookingState(user, fields);
            case "work-open" -> workshop.openWork(user, fields);
            case "work-assign" -> workshop.assign(user, fields);
            case "work-inspect" -> workshop.inspect(user, fields);
            case "work-estimate" -> workshop.estimate(user, fields);
            case "work-approval" -> workshop.approval(user, fields);
            case "work-photo" -> admin.workPhoto(user, fields);
            case "profile-save" -> admin.profile(user, fields);
            case "contact-save" -> admin.contact(user, fields);
            case "client-save" -> admin.client(user, fields);
            case "legal-save" -> admin.legal(user, fields);
            case "gallery-save" -> admin.gallery(user, fields);
            case "expense-add" -> admin.expense(user, fields);
            case "expense-void" -> admin.voidExpense(user, fields);
            case "notification-read" -> admin.notification(user, fields);
            default -> throw Problem.missing();
        };
    }
}

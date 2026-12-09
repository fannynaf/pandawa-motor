package com.pandawamotor.backend.operations;

import java.math.BigDecimal;
import java.time.LocalDate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

/** Populates the separate, opt-in training database during first administrator setup. */
final class DemoData {
    private final Database db;

    DemoData(Database db) {
        this.db = db;
    }

    void populate(Operator admin, String password, BCryptPasswordEncoder passwords) {
        long cashier = user("CASHIER","demo.kasir",password,passwords);
        long mechanic = user("MECHANIC","demo.mekanik",password,passwords);
        long customerUser = user("CUSTOMER","demo.pelanggan",password,passwords);
        db.insert("INSERT INTO employees(user_id,employee_code,full_name) VALUES (?,?,?)",cashier,"DEMO-KAS","Kasir DEMO");
        long employee = db.insert("INSERT INTO employees(user_id,employee_code,full_name,specialties) VALUES (?,?,?,?)",
            mechanic,"DEMO-MEK","Mekanik DEMO","Perawatan berkala dan kaki-kaki");
        long customer = db.insert("INSERT INTO customers(user_id,customer_code,full_name) VALUES (?,?,?)",
            customerUser,"DEMO-CUS","Pelanggan DEMO");
        long vehicle = db.insert("""
            INSERT INTO vehicles(customer_id,plate_number,make,model,model_year,odometer_km) VALUES (?,?,?,?,?,?)
            """,customer,"B1234DMO","Toyota","Avanza",2019,45000);
        long location = Database.number(db.one("SELECT id FROM stock_locations WHERE code='UTAMA'"),"id");
        product(admin,location,"FILTER-OLI","DEMO-FLT","Filter oli DEMO","85000","35000",12);
        product(admin,location,"KAMPAS-REM","DEMO-KRM","Kampas rem DEMO","250000","160000",6);
        product(admin,location,"BUSI","DEMO-BSI","Busi DEMO","49000","23000",24);
        db.insert("INSERT INTO suppliers(supplier_code,name,contact_name) VALUES (?,?,?)",
            "DEMO-SUP","Pemasok sparepart DEMO","Narahubung DEMO");

        long service = Database.number(db.one("SELECT id FROM service_packages WHERE service_code='GANTI-OLI'"),"id");
        db.execute("UPDATE service_packages SET base_price=75000,duration_minutes=40 WHERE id=?",service);
        var tomorrow = LocalDate.now(Database.JAKARTA).plusDays(1).atTime(9,0);
        db.insert("INSERT INTO mechanic_schedules(employee_id,starts_at,ends_at) VALUES (?,?,?)",
            employee,Database.utc(tomorrow.minusHours(1)),Database.utc(tomorrow.plusHours(7)));
        long booking = db.insert("""
            INSERT INTO bookings(customer_id,vehicle_id,created_by,booking_number,request_id,starts_at,ends_at,complaint,estimated_cost)
            VALUES (?,?,?,?,?,?,?,?,?)
            """,customer,vehicle,admin.id(),"DEMO-BKG",java.util.UUID.randomUUID().toString(),
            Database.utc(tomorrow),Database.utc(tomorrow.plusMinutes(40)),"Contoh booking ganti oli",75000);
        db.execute("INSERT INTO booking_services(booking_id,service_id) VALUES (?,?)",booking,service);
        db.audit(admin,"DEMO_SETUP","COMPANY_PROFILE",null);
    }

    private long user(String role,String name,String password,BCryptPasswordEncoder encoder) {
        long id = Database.number(db.one("SELECT id FROM roles WHERE code=?",role),"id");
        return db.insert("INSERT INTO users(role_id,username,password_hash) VALUES (?,?,?)",id,name,encoder.encode(password));
    }

    private void product(Operator admin,long location,String category,String sku,String name,String selling,String buying,int units) {
        long categoryId = Database.number(db.one("SELECT id FROM categories WHERE code=?",category),"id");
        var cost = new BigDecimal(buying);
        long item = db.insert("INSERT INTO products(category_id,sku,name,selling_price) VALUES (?,?,?,?)",
            categoryId,sku,name,new BigDecimal(selling));
        db.execute("INSERT INTO inventory_balances(product_id,location_id,stock_qty,minimum_qty,average_unit_cost) VALUES (?,?,?,?,?)",
            item,location,units,3,cost);
        db.insert("""
            INSERT INTO stock_movements(product_id,location_id,actor_id,event_key,reason,quantity_delta,unit_cost,notes)
            VALUES (?,?,?,?,?,?,?,?)
            """,item,location,admin.id(),sku,"ADJUSTMENT",units,cost,"Saldo pembukaan DEMO");
    }
}

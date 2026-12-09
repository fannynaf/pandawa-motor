package com.pandawamotor.desktop.ui;

import static com.pandawamotor.desktop.ui.Forms.*;
import java.util.List;

final class Views {
    static final String ALL = "*";
    static final String ADMIN = "SUPER_ADMIN,OWNER";
    static final String OFFICE = ADMIN + ",CASHIER";
    static final String WORK = ADMIN + ",MECHANIC";
    static final String SERVICE = OFFICE + ",MECHANIC";
    static final String BUY = OFFICE + ",CUSTOMER";
    static final String CUSTOMER = "CUSTOMER";
    static final String PAYMENT = "CASH=Tunai|TRANSFER=Transfer|QRIS_DEMO=QRIS simulasi";
    static final List<Field> SALE_LINES = List.of(choose("productId","Produk / SKU","products"),text("quantity","Jumlah"));
    static final List<Field> PURCHASE_LINES = List.of(choose("productId","Produk","products"),text("quantity","Jumlah"),
        text("cost","Harga beli per unit"));
    static final List<Field> WORK_LINES = List.of(options("type","Jenis biaya","SERVICE=Jasa|PRODUCT=Sparepart"),
        choose("serviceId","Jasa","services"),choose("productId","Sparepart","products"),
        text("quantity","Jumlah"),text("price","Harga satuan (opsional jika harga master tersedia)"));

    record Column(String key, String label) {}
    record Action(String title, String code, String roles, boolean row, List<Field> fields, List<Field> lines) {}
    record View(String key, String label, String description, String roles, List<Column> columns, List<Action> actions) {}

    static boolean allowed(String roles, String role) {
        return ALL.equals(roles) || List.of(roles.split(",")).contains(role);
    }

    private static View view(String key, String label, String description, String roles, String columns, Action... actions) {
        var entries = java.util.Arrays.stream(columns.split("\\|")).map(column -> {
            var fields = column.split("=", 2);
            return new Column(fields[0], fields[1]);
        }).toList();
        return new View(key, label, description, roles, entries, List.of(actions));
    }

    private static Action add(String title, String code, String roles, Field... fields) {
        return new Action(title, code, roles, false, List.of(fields), List.of());
    }

    private static Action row(String title, String code, String roles, Field... fields) {
        return new Action(title, code, roles, true, List.of(fields), List.of());
    }

    private static Action lines(String title, String code, String roles, boolean row, List<Field> items, Field... fields) {
        return new Action(title, code, roles, row, List.of(fields), items);
    }

    private static final Field CUSTOMER_FIELD = choose("customerId","Pelanggan","customers");
    private static final Field VEHICLE = choose("vehicleId","Kendaraan / nomor polisi","vehicles");
    private static final Field LOCATION = choose("locationId","Lokasi stok (opsional)","locations");
    private static final Field MECHANIC = choose("mechanicId","Mekanik","mechanics");
    private static final Field START = text("start","Mulai · YYYY-MM-DD HH:mm");
    private static final Field END = text("end","Selesai · YYYY-MM-DD HH:mm");
    private static final Field IMAGE = file("image","Foto PNG atau JPEG");
    private static final Field REASON = area("reason","Alasan");
    private static final Field NOTES = area("notes","Catatan");
    private static final Field[] PRODUCT = {text("sku","SKU"),text("barcode","Barcode (opsional)"),text("name","Nama produk"),
        choose("categoryId","Kategori","categories"),choose("brandId","Merek (opsional)","brands"),
        text("price","Harga jual"),area("description","Deskripsi")};
    private static final Field[] PERSON = {text("name","Nama lengkap"),text("phone","Telepon"),text("email","Email")};
    private static final Field[] VEHICLE_FIELDS = {CUSTOMER_FIELD,text("plate","Nomor polisi"),text("make","Merek"),
        text("model","Model"),text("year","Tahun"),text("kilometers","Kilometer")};
    private static final Field[] SUPPLIER = {text("name","Nama pemasok"),text("contact","Narahubung"),
        text("phone","Telepon"),text("email","Email"),area("address","Alamat")};
    private static final Field[] SERVICE_FIELDS = {text("code","Kode layanan"),text("name","Nama layanan"),
        text("price","Harga resmi (opsional)"),text("duration","Durasi menit (opsional)"),
        text("mechanics","Jumlah mekanik"),area("description","Deskripsi")};
    private static final Field[] GALLERY = {text("title","Judul"),area("description","Keterangan"),text("category","Kategori"),
        text("position","Urutan tampil"),check("active","Tampilkan"),IMAGE};
    private static final Field[] CONTACT = {options("type","Jenis","PHONE=Telepon|WHATSAPP=WhatsApp|EMAIL=Email|INSTAGRAM=Instagram"),
        text("value","Kontak"),text("label","Label"),check("public","Tampilkan di profil dan invoice")};
    private static final Field[] LEGAL = {text("type","Jenis dokumen"),text("number","Nomor dokumen"),text("issuer","Penerbit"),NOTES};
    private static final Field[] CLIENT = {text("name","Nama referensi"),text("category","Kategori"),check("active","Tampilkan")};

    static List<View> all() {
        return List.of(
            view("products","Katalog","Cari sparepart, lihat ketersediaan, dan mulai penjualan.",ALL,
                "sku=SKU|name=Sparepart|category=Kategori|brand=Merek|price=Harga (Rp)|available=Tersedia|active=Aktif",
                lines("Transaksi POS","checkout",OFFICE,false,SALE_LINES,CUSTOMER_FIELD,LOCATION,
                    text("voucher","Voucher (opsional)"),text("payment","Bayar sekarang (opsional)"),
                    options("method","Metode",PAYMENT),text("tendered","Uang diterima jika tunai"),
                    text("reference","Referensi transfer")),
                row("Masukkan ke keranjang","@cart-add",CUSTOMER,text("quantity","Jumlah")),
                row("Detail barang","@product",ALL),
                add("Produk baru","product-save",ADMIN,PRODUCT),
                row("Edit produk","product-save",ADMIN,PRODUCT),
                row("Foto produk","product-photo",ADMIN,IMAGE),
                row("Status produk","product-state",ADMIN,check("active","Aktifkan produk")),
                row("Kompatibilitas","compatibility",ADMIN,text("make","Merek kendaraan"),text("model","Model"),
                    text("yearFrom","Tahun awal"),text("yearTo","Tahun akhir"))),
            view("cart","Keranjang","Ubah jumlah barang dan kirim pesanan.",CUSTOMER,"sku=SKU|name=Barang|price=Harga (Rp)|quantity=Jumlah",
                lines("Ubah keranjang","cart-save",CUSTOMER,false,SALE_LINES),
                lines("Checkout","checkout",CUSTOMER,false,SALE_LINES,text("voucher","Voucher (opsional)"),
                    area("address","Alamat/bukti pengambilan (opsional)"))),
            view("orders","Pesanan","Pantau penjualan POS dan pesanan pelanggan.",BUY,
                "number=Nomor pesanan|customer=Pelanggan|channel=Kanal|status=Status|total=Total (Rp)|paid=Dibayar (Rp)",
                row("Invoice","@invoice",BUY),
                row("Ubah status","order-state",OFFICE,options("status","Status","CONFIRMED=Konfirmasi|FULFILLED=Serahkan barang|CANCELLED=Batalkan"),REASON),
                row("Batalkan pesanan","@order-cancel",CUSTOMER),
                row("Tulis ulasan","@review",CUSTOMER)),
            view("invoices","Invoice","Periksa sisa tagihan, pembayaran parsial, dan struk.",BUY,
                "number=Nomor invoice|customer=Pelanggan|status=Status|total=Total (Rp)|paid=Dibayar (Rp)|issued_at=Diterbitkan",
                row("Lihat / cetak","@invoice",BUY),
                row("Catat pembayaran","payment-add",OFFICE,text("payment","Jumlah pembayaran"),
                    options("method","Metode",PAYMENT),text("tendered","Uang diterima jika tunai"),text("reference","Referensi transfer")),
                row("Refund","@refund",ADMIN)),
            view("cash","Sesi kas","Buka kas, catat uang masuk/keluar, dan cocokkan kas penutupan.",OFFICE,
                "username=Kasir|opened_at=Dibuka|closed_at=Ditutup|opening_cash=Kas awal (Rp)|expected=Kas sistem (Rp)|counted_cash=Kas aktual (Rp)",
                add("Buka sesi","cash-open",OFFICE,text("cash","Kas awal")),add("Tutup sesi","cash-close",OFFICE,text("cash","Kas aktual")),
                add("Mutasi kas","cash-movement",OFFICE,options("direction","Arah","IN=Kas masuk|OUT=Kas keluar"),
                    text("amount","Jumlah"),text("reason","Alasan"))),
            view("stock","Persediaan","Lihat stok fisik, cadangan pesanan, dan batas stok minimum.",OFFICE,
                "sku=SKU|name=Barang|location=Lokasi|stock=Fisik|reserved=Dicadangkan|available=Tersedia|minimum=Minimum|average_cost=HPP rata-rata (Rp)",
                add("Penyesuaian stok","stock-adjust",ADMIN,choose("productId","Produk","products"),LOCATION,
                    text("quantity","Perubahan jumlah (+/−)"),text("cost","Harga per unit jika stok bertambah"),REASON),
                add("Transfer stok","stock-transfer",ADMIN,choose("productId","Produk","products"),
                    choose("fromId","Lokasi asal","locations"),choose("toId","Lokasi tujuan","locations"),text("quantity","Jumlah"),REASON),
                row("Batas minimum","stock-minimum",ADMIN,text("minimum","Stok minimum")),
                add("Lokasi baru","location-add",ADMIN,text("code","Kode lokasi"),text("name","Nama lokasi"))),
            view("movements","Mutasi stok","Riwayat penerimaan, penjualan, servis, transfer, dan retur.",ADMIN,
                "date=Waktu|product=Barang|location=Lokasi|reason=Jenis|quantity=Perubahan|unit_cost=HPP per unit (Rp)|username=Petugas"),
            view("categories","Kategori","Kelola kategori sparepart.",ADMIN,"code=Kode|name=Nama",
                add("Tambah kategori","category-save",ADMIN,text("code","Kode"),text("name","Nama")),
                row("Edit kategori","category-save",ADMIN,text("code","Kode"),text("name","Nama"))),
            view("brands","Merek","Kelola merek sparepart.",ADMIN,"name=Merek",
                add("Tambah merek","brand-save",ADMIN,text("name","Nama")),row("Edit merek","brand-save",ADMIN,text("name","Nama"))),
            view("suppliers","Pemasok","Simpan pemasok dan narahubung pembelian.",ADMIN,
                "code=Kode|name=Pemasok|contact=Narahubung|phone=Telepon|email=Email",add("Tambah pemasok","supplier-save",ADMIN,SUPPLIER),
                row("Edit pemasok","supplier-save",ADMIN,SUPPLIER)),
            view("purchases","Pembelian","Buat purchase order dan terima barang sedikit demi sedikit.",ADMIN,
                "number=Nomor PO|supplier=Pemasok|status=Status|total=Total (Rp)|created_at=Dibuat",
                lines("Buat PO","purchase-add",ADMIN,false,PURCHASE_LINES,choose("supplierId","Pemasok","suppliers")),
                row("Lihat baris PO","@purchase",ADMIN),
                row("Ubah status","purchase-state",ADMIN,options("status","Tindakan","ORDERED=Pesan|CANCELLED=Batalkan")),
                row("Terima barang","@receive",ADMIN)),
            view("bookings","Booking","Atur jadwal servis berdasarkan kendaraan, mekanik, dan area bengkel.",ALL,
                "number=Booking|customer=Pelanggan|plate=Nomor polisi|service=Layanan|starts=Mulai WIB|ends=Selesai WIB|status=Status",
                add("Ajukan booking","booking-add",BUY,CUSTOMER_FIELD,VEHICLE,choose("serviceId","Layanan","services"),START,
                    text("minutes","Durasi menit (opsional)"),area("complaint","Keluhan")),
                row("Konfirmasi / jadwal ulang","@confirm",OFFICE,choose("bayId","Area servis","bays"),MECHANIC,
                    choose("secondMechanicId","Mekanik kedua (opsional)","mechanics"),
                    choose("thirdMechanicId","Mekanik ketiga (opsional)","mechanics"),START,END),
                row("Check-in","@checkin",OFFICE,text("kilometers","Kilometer saat datang"),NOTES),
                row("Batalkan booking","@booking-cancel",BUY),row("Tandai tidak hadir","@booking-no-show",OFFICE)),
            view("work-orders","Work order","Kelola inspeksi, estimasi, persetujuan, pengerjaan, dan quality check.",ALL,
                "number=Nomor WO|customer=Pelanggan|plate=Nomor polisi|status=Status|estimate=Estimasi (Rp)|version=Versi estimasi",
                add("Servis datang langsung","work-open",OFFICE,CUSTOMER_FIELD,VEHICLE,text("kilometers","Kilometer saat datang"),
                    area("complaint","Keluhan"),MECHANIC,NOTES),
                row("Detail dan riwayat","@work",ALL),row("Tugaskan mekanik","work-assign",OFFICE,MECHANIC),
                row("Catat inspeksi","work-inspect",WORK,area("diagnosis","Diagnosa"),NOTES),
                lines("Buat estimasi","work-estimate",WORK,true,WORK_LINES),
                row("Keputusan estimasi","work-approval",BUY,check("approved","Setujui estimasi"),NOTES),
                row("Perbarui pekerjaan","work-advance",WORK,
                    options("status","Status selanjutnya","IN_PROGRESS=Mulai / lanjutkan|WAITING_PARTS=Menunggu sparepart|QUALITY_CHECK=Ajukan pemeriksaan akhir|COMPLETED=Lulus QC dan selesai|CANCELLED=Batalkan"),
                    NOTES),
                row("Foto kendaraan","work-photo",SERVICE,IMAGE,text("caption","Keterangan")),
                row("Invoice servis","@invoice",BUY)),
            view("mechanics","Mekanik","Daftar mekanik aktif dan jumlah pekerjaan yang ditugaskan.",OFFICE,
                "code=Kode|name=Mekanik|specialties=Keahlian|workload=Pekerjaan aktif"),
            view("shifts","Jadwal mekanik","Jam kerja dan ketersediaan mekanik bengkel.",SERVICE,
                "mechanic=Mekanik|starts=Mulai WIB|ends=Selesai WIB",add("Tambah shift","shift-add",ADMIN,MECHANIC,START,END),
                add("Tambah area servis","bay-add",ADMIN,text("code","Kode area"),text("name","Nama area"))),
            view("customers","Pelanggan","Simpan kontak pelanggan dan alamat penagihan.",BUY,
                "code=Kode|name=Nama|phone=Telepon|email=Email",
                add("Pelanggan baru","customer-save",OFFICE,PERSON),row("Edit profil","customer-save",BUY,PERSON),
                row("Alamat pelanggan","@addresses",BUY)),
            view("vehicles","Kendaraan","Simpan kendaraan dan kilometer terakhir.",BUY,
                "plate=Nomor polisi|customer=Pelanggan|make=Merek|model=Model|year=Tahun|kilometers=Kilometer",
                add("Tambah kendaraan","vehicle-save",BUY,VEHICLE_FIELDS),row("Edit kendaraan","vehicle-save",BUY,VEHICLE_FIELDS)),
            view("services","Layanan","Daftar layanan bengkel dan pengaturan harga serta durasi.",ALL,
                "code=Kode|name=Layanan|price=Harga (Rp)|duration=Durasi (menit)|mechanics=Mekanik",
                add("Tambah layanan","service-save",ADMIN,SERVICE_FIELDS),row("Edit layanan","service-save",ADMIN,SERVICE_FIELDS)),
            view("vouchers","Voucher","Atur potongan dan masa berlaku voucher.",ADMIN,
                "code=Kode|type=Jenis|value=Nilai|quota=Kuota|starts_at=Mulai|ends_at=Berakhir",
                add("Tambah voucher","voucher-add",ADMIN,text("code","Kode voucher"),options("type","Jenis","FIXED=Nominal|PERCENT=Persen"),
                    text("value","Nilai"),text("quota","Kuota (opsional)"),text("starts","Mulai · YYYY-MM-DD HH:mm"),
                    text("ends","Berakhir · YYYY-MM-DD HH:mm"))),
            view("expenses","Pengeluaran","Catat biaya operasional untuk rekap keuangan.",ADMIN,
                "date=Tanggal|category=Kategori|description=Keterangan|amount=Jumlah (Rp)|cancelled=Dibatalkan",
                add("Catat biaya","expense-add",ADMIN,date("date","Tanggal"),text("category","Kategori"),
                    area("description","Keterangan"),text("amount","Jumlah")),
                row("Batalkan biaya","expense-void",ADMIN)),
            view("notifications","Notifikasi","Lihat pembaruan booking, pesanan, dan hasil servis.",ALL,
                "title=Judul|message=Pesan|is_read=Dibaca|created_at=Waktu",row("Tandai dibaca","notification-read",ALL)),
            view("contacts","Kontak bengkel","Lihat dan kelola kontak resmi yang tampil di profil dan tagihan.",ALL,
                "type=Jenis|label=Label|value=Kontak|public=Tampil",add("Kontak baru","contact-save",ADMIN,CONTACT),
                row("Edit kontak","contact-save",ADMIN,CONTACT)),
            view("clients","Referensi klien","Nama yang ditampilkan sebagai referensi pada profil perusahaan.",ALL,
                "name=Nama referensi|category=Kategori|active=Tampil",
                add("Referensi baru","client-save",ADMIN,CLIENT),row("Edit referensi","client-save",ADMIN,CLIENT)),
            view("gallery","Galeri","Foto kegiatan dan fasilitas bengkel.",ALL,"title=Foto|category=Kategori|description=Keterangan|active=Tampil",
                row("Lihat foto","@image",ALL),add("Unggah foto","gallery-save",ADMIN,GALLERY),
                row("Edit foto","gallery-save",ADMIN,GALLERY)),
            view("legal","Legalitas","Informasi usaha yang hanya ditampilkan kepada pengelola.",ADMIN,
                "type=Jenis dokumen|number=Nomor|issuer=Penerbit|notes=Catatan",
                add("Tambah legalitas","legal-save",ADMIN,LEGAL),row("Edit legalitas","legal-save",ADMIN,LEGAL)),
            view("users","Pengguna","Buat akun sesuai peran dan atur akses pengguna.",ADMIN,"username=Nama pengguna|name=Nama|role=Peran|active=Aktif",
                add("Buat akun","user-save",ADMIN,text("username","Nama pengguna"),text("name","Nama lengkap"),password("password","Kata sandi"),
                    options("role","Peran","OWNER=Owner|CASHIER=Kasir|MECHANIC=Mekanik|CUSTOMER=Pelanggan"),text("specialties","Keahlian mekanik")),
                row("Status akun","user-state",ADMIN,check("active","Aktifkan akun"))),
            view("audit","Audit","Jejak perubahan penting di sistem.",ADMIN,"created_at=Waktu|username=Pengguna|action=Tindakan|entity=Data|entity_id=ID")
        );
    }
}

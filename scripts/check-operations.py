"""Exercise the POS and workshop flow against a fresh, disposable database."""
import json
import os
from datetime import datetime, timedelta
from urllib.error import HTTPError
from urllib.request import Request, urlopen
from uuid import uuid4
from zoneinfo import ZoneInfo

base = os.environ.get("PANDAWA_TEST_API", "http://127.0.0.1:18080")
secret = os.environ["PANDAWA_BOOTSTRAP_KEY"]
username = "integration.admin"
password = uuid4().hex + "!Test"
token = None


def request(path, body=None, expected=200, auth=None):
    headers = {"Accept": "application/json"}
    if body is not None:
        headers["Content-Type"] = "application/json"
    if auth or token:
        headers["Authorization"] = f"Bearer {auth or token}"
    req = Request(
        base + "/api" + path,
        data=json.dumps(body).encode() if body is not None else None,
        headers=headers,
    )
    try:
        with urlopen(req, timeout=15) as response:
            status, raw = response.status, response.read()
    except HTTPError as error:
        status, raw = error.code, error.read()
    assert status == expected, f"{path}: expected HTTP {expected}, got {status}: {raw[:600]}"
    return json.loads(raw) if raw else None


def mutate(action, expected=200, auth=None, **data):
    data.setdefault("requestId", str(uuid4()))
    return request("/actions/" + action, data, expected=expected, auth=auth)


assert request("/auth/state")["setupRequired"]
token = request("/auth/setup", {"setupKey": secret, "username": username, "password": password})["token"]
assert request("/auth/me")["role"] == "SUPER_ADMIN"
request("/auth/setup", {"setupKey": secret, "username": username, "password": password}, expected=409)
category = request("/data/categories")[0]["id"]
product = mutate("product-save", sku="FLOW-PART", name="Filter demo", categoryId=category, price="125000")["id"]
supplier = mutate("supplier-save", name="Pemasok demo")["id"]
purchase = mutate("purchase-add", supplierId=supplier,
                  items=[{"productId": product, "quantity": 3, "cost": "50000"}])["id"]
mutate("purchase-state", id=purchase, status="ORDERED")
line = request(f"/data/purchase-items?id={purchase}")[0]["id"]
mutate("purchase-receive", id=purchase, items=[{"purchaseItemId": line, "quantity": 2}])
assert request(f"/data/purchase-items?id={purchase}")[0]["remaining"] == 1

mutate("cash-open", cash="100000")
request_id = str(uuid4())
sale = dict(items=[{"productId": product, "quantity": 1}], payment="50000", tendered="60000",
            method="CASH", requestId=request_id)
first = mutate("checkout", **sale)
assert mutate("checkout", **sale) == first
mutate("checkout", expected=409, items=[{"productId": product, "quantity": 2}])
invoice = request(f"/invoices/{first['invoiceId']}")
assert invoice["paid"] == 50000 and invoice["payments"][0]["change_due"] == 10000
mutate("payment-add", id=first["invoiceId"], payment="75000", method="TRANSFER", reference="FLOW-TRF")
assert request(f"/invoices/{first['invoiceId']}")["paid"] == 125000
mutate("cash-close", cash="150000")
assert request("/data/cash")[0]["expected"] == 150000
print("Pembelian parsial, stok, POS, idempotensi dan pembayaran parsial lolos.", flush=True)

customer = mutate("customer-save", name="Pelanggan demo")["id"]
vehicle = mutate("vehicle-save", customerId=customer, plate="B1234TST", make="Toyota", model="Avanza", kilometers=1000)["id"]
vehicle_two = mutate("vehicle-save", customerId=customer, plate="B5678TST", make="Toyota", model="Veloz", kilometers=1200)["id"]
mechanic_password = uuid4().hex + "!Mekanik"
mutate("user-save", username="integration.mechanic", name="Mekanik demo", role="MECHANIC", password=mechanic_password)
mechanic = request("/data/mechanics")[0]["id"]
mechanic_token = request("/auth/login", {"username": "integration.mechanic", "password": mechanic_password})["token"]
request("/reports/summary", expected=403, auth=mechanic_token)
customer_password = uuid4().hex + "!Customer"
mutate("user-save", username="integration.customer", name="Akun pelanggan demo", role="CUSTOMER", password=customer_password)
customer_token = request("/auth/login", {"username": "integration.customer", "password": customer_password})["token"]
assert len(request("/data/customers", auth=customer_token)) == 1
request(f"/invoices/{first['invoiceId']}", expected=404, auth=customer_token)

service = request("/data/services")[0]["id"]
bay = request("/data/bays")[0]["id"]
future = datetime.now(ZoneInfo("Asia/Jakarta")).replace(hour=9, minute=0, second=0, microsecond=0) + timedelta(days=2)
clock = lambda stamp: stamp.strftime("%Y-%m-%d %H:%M")
mutate("shift-add", mechanicId=mechanic, start=clock(future), end=clock(future + timedelta(hours=6)))
bookings = [
    mutate("booking-add", customerId=customer, vehicleId=item, serviceId=service, start=clock(future),
           minutes=45, complaint="Getaran roda")["id"]
    for item in (vehicle, vehicle_two)
]
mutate("booking-state", id=bookings[0], status="CONFIRMED", bayId=bay, mechanicId=mechanic)
mutate("booking-state", expected=409, id=bookings[1], status="CONFIRMED", bayId=bay, mechanicId=mechanic)
work = mutate("work-open", bookingId=bookings[0], kilometers=1200)["id"]
mutate("work-inspect", auth=mechanic_token, id=work, diagnosis="Perlu dicoba servis dan ganti filter.")
mutate("work-estimate", auth=mechanic_token, id=work,
       items=[{"type": "SERVICE", "itemId": service, "quantity": 1, "price": "80000"},
              {"type": "PRODUCT", "itemId": product, "quantity": 1}])
mutate("work-approval", id=work, approved=True, version=1)
mutate("work-advance", auth=mechanic_token, id=work, status="IN_PROGRESS")
mutate("work-advance", auth=mechanic_token, id=work, status="QUALITY_CHECK")
finished = mutate("work-advance", auth=mechanic_token, id=work, status="COMPLETED", notes="QC selesai")
assert request(f"/invoices/{finished['invoiceId']}")["total"] == 205000
assert request("/data/stock")[0]["stock"] == 0
summary = request("/reports/summary")
assert summary["revenue"] == 330000 and summary["cost"] == 100000
print("Akses berbasis peran, konflik booking, work order, invoice dan laporan lolos.", flush=True)

for view in ("movements", "orders", "work-orders", "bookings", "cash", "notifications", "purchases",
             "categories", "brands", "locations", "bays", "mechanics", "shifts", "suppliers", "vouchers",
             "expenses", "audit", "contacts", "clients", "gallery", "legal", "users", "invoices"):
    assert isinstance(request("/data/" + view), list), view
assert request("/company-profile")["brand"] == "PANDAWA MOTOR"
print("Daftar operasional dan profil perusahaan dapat dibaca.", flush=True)

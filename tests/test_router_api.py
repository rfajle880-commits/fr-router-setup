#!/usr/bin/env python3
"""
Local Integration Test Suite for FR Router Setup OpenWrt Backend (Lua API + SQLite Schema + Shell Scripts)
"""
import json
import os
import shutil
import sqlite3
import stat
import subprocess
import sys
import tempfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
API_LUA = os.path.join(ROOT, "router", "api", "api.lua")
SCHEMA_SQL = os.path.join(ROOT, "router", "db", "schema.sql")
SCRIPTS_DIR = os.path.join(ROOT, "router", "scripts")


def create_sqlite3_shim(shim_dir):
    shim_path = os.path.join(shim_dir, "sqlite3")
    code = """#!/usr/bin/env python3
import sys, sqlite3

args = sys.argv[1:]
sep = "|"
db_path = None
sql_arg = None

i = 0
while i < len(args):
    a = args[i]
    if a in ("-batch", "-noheader"):
        i += 1
    elif a in ("-separator", "-cmd"):
        if a == "-separator":
            sep = args[i + 1]
        i += 2
    elif a.startswith("-"):
        i += 1
    elif db_path is None:
        db_path = a
        i += 1
    else:
        sql_arg = a
        i += 1

sql = sql_arg if sql_arg is not None else sys.stdin.read()
conn = sqlite3.connect(db_path)
cur = conn.cursor()

# Execute statements sequentially and print rows for SELECTs
stmts = [s.strip() for s in sql.split(";") if s.strip()]
# Handle BEGIN/COMMIT blocks properly via executescript if no SELECT, or parse individually
in_tx = False
for s in stmts:
    up = s.upper()
    if up in ("BEGIN", "BEGIN TRANSACTION"):
        conn.execute("BEGIN")
        in_tx = True
    elif up == "COMMIT":
        conn.commit()
        in_tx = False
    else:
        cur.execute(s)
        if cur.description:
            for row in cur.fetchall():
                print(sep.join("" if v is None else str(v) for v in row))
if not in_tx:
    conn.commit()
conn.close()
"""
    with open(shim_path, "w") as f:
        f.write(code)
    os.chmod(shim_path, stat.S_IRWXU)


def call_api(env_base, method, path, body=None, query="", token=None, remote_addr="192.168.1.50"):
    env = env_base.copy()
    env["REQUEST_METHOD"] = method
    env["PATH_INFO"] = path
    env["QUERY_STRING"] = query
    env["REMOTE_ADDR"] = remote_addr
    if token:
        env["HTTP_AUTHORIZATION"] = f"Bearer {token}"
    raw_body = json.dumps(body).encode("utf-8") if body is not None else b""
    env["CONTENT_LENGTH"] = str(len(raw_body))

    proc = subprocess.run(
        ["lua", API_LUA],
        input=raw_body,
        stdout=subprocess.PIPE,
        stderr=subprocess.PIPE,
        env=env,
        check=False,
    )
    assert proc.returncode == 0, f"Lua error on {method} {path}: {proc.stderr.decode()}"
    out = proc.stdout.decode("utf-8")
    header_part, json_part = out.split("\r\n\r\n", 1)
    status_line = [l for l in header_part.split("\r\n") if l.startswith("Status:")][0]
    status_code = int(status_line.split()[1])
    return status_code, json.loads(json_part)


def test_shell_syntax():
    for fn in os.listdir(SCRIPTS_DIR):
        if fn.endswith(".sh"):
            p = os.path.join(SCRIPTS_DIR, fn)
            r = subprocess.run(["sh", "-n", p], stdout=subprocess.PIPE, stderr=subprocess.PIPE)
            assert r.returncode == 0, f"Syntax error in {fn}: {r.stderr.decode()}"
    print("[PASS] Shell syntax checks (sh -n) on all router scripts")


def test_full_api_flow():
    tmpdir = tempfile.mkdtemp(prefix="fr_test_")
    try:
        shim_dir = os.path.join(tmpdir, "bin")
        os.makedirs(shim_dir)
        create_sqlite3_shim(shim_dir)

        db_path = os.path.join(tmpdir, "fr_router.db")
        with open(SCHEMA_SQL, "r") as f:
            schema = f.read()
        conn = sqlite3.connect(db_path)
        conn.executescript(schema)
        # Seed initial super_admin (plain sha256 of "secret123")
        import hashlib
        pw_hash = hashlib.sha256(b"secret123").hexdigest()
        conn.execute(
            "INSERT INTO admins (username, password_hash, role, api_token, is_active) VALUES (?, ?, ?, ?, 1)",
            ("admin", pw_hash, "super_admin", "adm_initial_token_123"),
        )
        conn.commit()
        conn.close()

        arp_file = os.path.join(tmpdir, "arp")
        with open(arp_file, "w") as f:
            f.write("IP address       HW type     Flags       HW address            Mask     Device\n")
            f.write("192.168.1.50     0x1         0x2         aa:bb:cc:dd:ee:01     *        br-lan\n")

        env = os.environ.copy()
        env["PATH"] = shim_dir + ":" + env.get("PATH", "")
        env["FR_DB_PATH"] = db_path
        env["FR_ARP_FILE"] = arp_file
        env["FR_DRY_RUN"] = "1"
        env["TMPDIR"] = tmpdir

        # 1. Public portal info
        code, data = call_api(env, "GET", "/portal/info")
        assert code == 200 and data["brand_name"] == "FR Router Setup"
        assert len(data["packages"]) == 5
        assert data["client_mac"] == "aa:bb:cc:dd:ee:01"
        pkg_id = data["packages"][0]["id"]
        print("[PASS] GET /portal/info + auto MAC resolution")

        # 2. Submit payment request + duplicate TrxID block
        code, data = call_api(env, "POST", "/portal/payment-request", {
            "phone": "01711223344",
            "package_id": pkg_id,
            "method": "bkash",
            "trx_id": "TRX998877"
        })
        assert code == 201 and data["status"] == "pending"

        code, dup = call_api(env, "POST", "/portal/payment-request", {
            "phone": "01799999999",
            "package_id": pkg_id,
            "method": "nagad",
            "trx_id": "trx998877"
        })
        assert code == 409 and dup.get("duplicate") is True
        print("[PASS] POST /portal/payment-request + Duplicate TrxID block (409)")

        # 3. Portal status = pending
        code, st = call_api(env, "GET", "/portal/status", query="mac=aa:bb:cc:dd:ee:01")
        assert code == 200 and st["state"] == "pending"

        # 4. Admin login + health
        code, login = call_api(env, "POST", "/admin/login", {"username": "admin", "password": "secret123"})
        assert code == 200 and login["token"] == "adm_initial_token_123"
        tok = login["token"]

        code, health = call_api(env, "GET", "/admin/health", token=tok)
        assert code == 200 and health["online"] is True and health["pending_requests"] == 1
        print("[PASS] POST /admin/login + GET /admin/health")

        # 5. Approve payment -> user becomes active
        code, reqs = call_api(env, "GET", "/admin/requests", query="status=pending", token=tok)
        assert code == 200 and len(reqs["requests"]) == 1
        rid = reqs["requests"][0]["id"]

        code, app_res = call_api(env, "POST", f"/admin/requests/{rid}/approve", token=tok)
        assert code == 200 and app_res["session_token"].startswith("FR-")
        session_pin = app_res["session_token"]

        code, st2 = call_api(env, "GET", "/portal/status", query="mac=aa:bb:cc:dd:ee:01")
        assert code == 200 and st2["state"] == "active" and st2["remaining_seconds"] > 0
        print("[PASS] Admin Approve + Auto-Activation status check")

        # 6. MAC Randomization Reconnect
        code, rec = call_api(env, "POST", "/portal/reconnect", {
            "phone": "01711223344",
            "token": session_pin,
            "mac_address": "aa:bb:cc:dd:ee:99"
        }, remote_addr="192.168.1.99")
        assert code == 200 and rec["mac_address"] == "aa:bb:cc:dd:ee:99"
        print("[PASS] POST /portal/reconnect (MAC Randomization Recovery)")

        # 7. Bulk Voucher Generate + Activate + Reuse Reject
        code, vg = call_api(env, "POST", "/admin/vouchers/generate", {"package_id": pkg_id, "count": 5}, token=tok)
        assert code == 201 and len(vg["codes"]) == 5
        vcode = vg["codes"][0]

        code, va = call_api(env, "POST", "/portal/voucher-activate", {
            "code": vcode,
            "mac_address": "11:22:33:44:55:66"
        })
        assert code == 200 and va["state"] == "active"

        code, va2 = call_api(env, "POST", "/portal/voucher-activate", {
            "code": vcode,
            "mac_address": "11:22:33:44:55:77"
        })
        assert code == 409
        print("[PASS] Bulk Voucher Generate + Activate + Reuse Rejection")

        # 8. Unlimited Admins Creation & Login with Salted Hash
        for idx in range(1, 4):
            code, ca = call_api(env, "POST", "/admin/admins", {
                "username": f"mgr{idx}",
                "password": f"pass{idx}00",
                "role": "manager"
            }, token=tok)
            assert code == 201 and ca["api_token"].startswith("adm_")
        code, mlogin = call_api(env, "POST", "/admin/login", {"username": "mgr2", "password": "pass200"})
        assert code == 200 and mlogin["admin"]["role"] == "manager"
        print("[PASS] Unlimited Admins creation & salted SHA-256 login")

        # 9. UCI Injection Guard + Valid Network Setup
        code, bad_net = call_api(env, "POST", "/admin/settings/network", {
            "wan_mode": "pppoe",
            "pppoe_user": "user;rm -rf /",
            "pppoe_pass": "1234"
        }, token=tok)
        assert code == 400
        code, ok_net = call_api(env, "POST", "/admin/settings/network", {
            "wan_mode": "pppoe",
            "pppoe_user": "fr_isp_01@isp",
            "pppoe_pass": "StrongPass99",
            "wifi_ssid": "FR Router - Bazar"
        }, token=tok)
        assert code == 200
        print("[PASS] Network UCI sanitization & injection block")

        # 10. Config Export & Import (Automation 2 Clone)
        code, exp = call_api(env, "GET", "/admin/config/export", token=tok)
        assert code == 200 and len(exp["packages"]) == 5
        code, imp = call_api(env, "POST", "/admin/config/import", exp, token=tok)
        assert code == 200
        print("[PASS] Automation 2 Config Export & Import Clone")

        # 11. WireGuard Hub, Spoke & Peer API endpoints
        fake_priv = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="
        fake_pub = "BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB="
        code, hub = call_api(env, "POST", "/admin/wireguard/hub", {
            "private_key": fake_priv,
            "public_key": fake_pub,
            "ip_cidr": "10.8.0.1/24",
            "listen_port": 51820,
            "public_endpoint": "hub.example.com"
        }, token=tok)
        assert code == 200 and hub["role"] == "hub"

        code, peer = call_api(env, "POST", "/admin/wireguard/peer", {
            "public_key": fake_pub,
            "allowed_ip": "10.8.0.2/32",
            "label": "AdminPhone-1"
        }, token=tok)
        assert code == 200 and peer["allowed_ip"] == "10.8.0.2/32"

        code, wg_st = call_api(env, "GET", "/admin/wireguard/status", token=tok)
        assert code == 200 and wg_st["wg_role"] == "hub" and wg_st["wg_hub_endpoint"] == "hub.example.com:51820"
        print("[PASS] WireGuard Hub / Peer / Status API endpoints")

        # 12. Package Add & Delete
        code, ap = call_api(env, "POST", "/admin/packages", {
            "name": "Temp Test Pack",
            "duration_minutes": 2880,
            "speed_down_kbps": 5120,
            "speed_up_kbps": 2048,
            "data_limit_mb": 0,
            "price_bdt": 33
        }, token=tok)
        assert code == 201
        code, pk_list = call_api(env, "GET", "/admin/packages", token=tok)
        temp_pkg = [p for p in pk_list["packages"] if p["name"] == "Temp Test Pack"][0]
        code, dp = call_api(env, "DELETE", f"/admin/packages/{temp_pkg['id']}", token=tok)
        assert code == 200
        code, pk_list2 = call_api(env, "GET", "/admin/packages", token=tok)
        assert all(p["id"] != temp_pkg["id"] for p in pk_list2["packages"])
        print("[PASS] Package Add & Delete API endpoints")

    finally:
        shutil.rmtree(tmpdir, ignore_errors=True)


if __name__ == "__main__":
    test_shell_syntax()
    test_full_api_flow()
    print("\nALL ROUTER BACKEND TESTS PASSED!")

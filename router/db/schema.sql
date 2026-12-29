-- FR Router Setup (এফ আর রাউটার সেটআপ)
-- SQLite Database Schema (Persistent on /etc/fr-router/fr_router.db)

PRAGMA journal_mode = WAL;
PRAGMA foreign_keys = ON;

CREATE TABLE IF NOT EXISTS admins (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    username TEXT NOT NULL UNIQUE,
    password_hash TEXT NOT NULL,
    role TEXT NOT NULL CHECK (role IN ('super_admin', 'manager')) DEFAULT 'manager',
    api_token TEXT NOT NULL UNIQUE,
    is_active INTEGER NOT NULL DEFAULT 1,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS packages (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    name TEXT NOT NULL,
    duration_minutes INTEGER NOT NULL,
    speed_down_kbps INTEGER NOT NULL,
    speed_up_kbps INTEGER NOT NULL,
    data_limit_mb INTEGER NOT NULL DEFAULT 0, -- 0 means unlimited data
    price_bdt INTEGER NOT NULL,
    is_active INTEGER NOT NULL DEFAULT 1
);

CREATE TABLE IF NOT EXISTS payment_requests (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    phone TEXT NOT NULL,
    mac_address TEXT NOT NULL,
    package_id INTEGER NOT NULL,
    method TEXT NOT NULL CHECK (method IN ('bkash', 'nagad')),
    trx_id TEXT NOT NULL UNIQUE,
    status TEXT NOT NULL CHECK (status IN ('pending', 'approved', 'rejected')) DEFAULT 'pending',
    approved_by_admin_id INTEGER,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (package_id) REFERENCES packages(id),
    FOREIGN KEY (approved_by_admin_id) REFERENCES admins(id)
);

CREATE TABLE IF NOT EXISTS users (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    phone TEXT NOT NULL,
    mac_address TEXT NOT NULL,
    ip_address TEXT DEFAULT '',
    session_token TEXT NOT NULL UNIQUE,
    package_id INTEGER NOT NULL,
    speed_down_kbps INTEGER NOT NULL,
    speed_up_kbps INTEGER NOT NULL,
    data_limit_mb INTEGER NOT NULL DEFAULT 0,
    data_used_mb INTEGER NOT NULL DEFAULT 0,
    started_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    expires_at DATETIME NOT NULL,
    status TEXT NOT NULL CHECK (status IN ('active', 'blocked', 'expired')) DEFAULT 'active',
    FOREIGN KEY (package_id) REFERENCES packages(id)
);

CREATE TABLE IF NOT EXISTS vouchers (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    code TEXT NOT NULL UNIQUE,
    package_id INTEGER NOT NULL,
    is_used INTEGER NOT NULL DEFAULT 0,
    used_by_mac TEXT,
    created_by_admin_id INTEGER,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    used_at DATETIME,
    FOREIGN KEY (package_id) REFERENCES packages(id),
    FOREIGN KEY (created_by_admin_id) REFERENCES admins(id)
);

CREATE TABLE IF NOT EXISTS router_settings (
    key TEXT PRIMARY KEY,
    value TEXT NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_payment_requests_status ON payment_requests(status);
CREATE INDEX IF NOT EXISTS idx_payment_requests_mac ON payment_requests(mac_address);
CREATE INDEX IF NOT EXISTS idx_users_mac_status ON users(mac_address, status);
CREATE INDEX IF NOT EXISTS idx_users_phone ON users(phone);
CREATE INDEX IF NOT EXISTS idx_vouchers_code ON vouchers(code);

-- Default Branding & Router Settings
INSERT OR IGNORE INTO router_settings (key, value) VALUES
    ('brand_name', 'FR Router Setup'),
    ('brand_name_bn', 'এফ আর রাউটার সেটআপ'),
    ('router_name', 'FR Router - Main'),
    ('bkash_no', '01700000000'),
    ('nagad_no', '01800000000'),
    ('wan_mode', 'dhcp'),
    ('pppoe_user', ''),
    ('wifi_ssid', 'FR Router Setup'),
    ('portal_notice', 'টাকা পাঠিয়ে আপনার মোবাইল নম্বর ও TrxID জমা দিন। অ্যাডমিন অনুমোদন করলেই ইন্টারনেট চালু হবে।'),
    ('wg_role', 'none'),
    ('wg_ip', ''),
    ('wg_hub_endpoint', ''),
    ('wg_hub_pubkey', '');

-- Default Starter Packages (Monthly base 500 BDT: round((500/30)*days))
INSERT INTO packages (name, duration_minutes, speed_down_kbps, speed_up_kbps, data_limit_mb, price_bdt, is_active)
SELECT '১ দিন প্যাক (5 Mbps)', 1440, 5120, 2048, 0, 17, 1
WHERE NOT EXISTS (SELECT 1 FROM packages);

INSERT INTO packages (name, duration_minutes, speed_down_kbps, speed_up_kbps, data_limit_mb, price_bdt, is_active)
SELECT '৩ দিন প্যাক (8 Mbps)', 4320, 8192, 3072, 0, 50, 1
WHERE (SELECT COUNT(*) FROM packages) = 1;

INSERT INTO packages (name, duration_minutes, speed_down_kbps, speed_up_kbps, data_limit_mb, price_bdt, is_active)
SELECT '৭ দিন সুপার (10 Mbps)', 10080, 10240, 4096, 15360, 117, 1
WHERE (SELECT COUNT(*) FROM packages) = 2;

INSERT INTO packages (name, duration_minutes, speed_down_kbps, speed_up_kbps, data_limit_mb, price_bdt, is_active)
SELECT '১৫ দিন ফ্যামিলি (15 Mbps)', 21600, 15360, 5120, 40960, 250, 1
WHERE (SELECT COUNT(*) FROM packages) = 3;

INSERT INTO packages (name, duration_minutes, speed_down_kbps, speed_up_kbps, data_limit_mb, price_bdt, is_active)
SELECT '৩০ দিন মাসিক (20 Mbps)', 43200, 20480, 8192, 0, 500, 1
WHERE (SELECT COUNT(*) FROM packages) = 4;

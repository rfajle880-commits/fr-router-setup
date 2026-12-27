#!/bin/sh
# FR Router Setup (এফ আর রাউটার সেটআপ)
# One-Click Idempotent OpenWrt Auto-Installer
# Executed locally or remotely via SSH by FR Router Setup Admin App

set -eu

FR_DIR="/etc/fr-router"
PORTAL_DIR="/www/fr-portal"
API_CGI="/www/api/v1"
DB_PATH="$FR_DIR/fr_router.db"

ROUTER_NAME="${1:-FR Router - Main}"
ADMIN_USER="${2:-admin}"
ADMIN_PASS_HASH="${3:-}"
ADMIN_TOKEN="${4:-}"

log_step() {
    echo "[FR-INSTALL] $1"
}

# 1. Hardware & Storage Check (Prevent Brick / Flash Overflow)
log_step "STEP 1/6: Checking OpenWrt hardware, RAM & Flash overlay..."
FREE_FLASH_KB="$(df -k /overlay 2>/dev/null | awk 'NR==2{print $4}' || df -k / | awk 'NR==2{print $4}')"
FREE_MEM_KB="$(awk '/MemAvailable:/{print $2}' /proc/meminfo 2>/dev/null || awk '/MemFree:/{print $2}' /proc/meminfo)"
log_step "Available overlay=${FREE_FLASH_KB:-0}KB, RAM=${FREE_MEM_KB:-0}KB"

if [ "${FREE_FLASH_KB:-0}" -lt 3072 ]; then
    echo "ERROR: Insufficient flash overlay space (< 3 MB free). Use extroot/USB overlay or a 16MB+ flash router." >&2
    exit 10
fi
if [ "${FREE_MEM_KB:-0}" -lt 16384 ]; then
    echo "ERROR: Insufficient free RAM (< 16 MB). Recommended 128MB+ RAM router." >&2
    exit 11
fi

# 2. Install Required OpenWrt Packages
log_step "STEP 2/6: Installing required OpenWrt packages..."
opkg update
for pkg in opennds uhttpd sqlite3-cli libsqlite3 lua tc-tiny kmod-sched-core kmod-ifb nftables wireguard-tools kmod-wireguard; do
    if ! opkg list-installed | grep -q "^${pkg} "; then
        opkg install "$pkg" || {
            # Fallback package names across OpenWrt 22/23/24
            case "$pkg" in
                tc-tiny) opkg install tc-full || opkg install tc || true ;;
                kmod-sched-core) opkg install kmod-sched || true ;;
                *) echo "WARNING: Could not install $pkg" >&2 ;;
            esac
        }
    fi
done

# 3. Deploy Persistent Directories, Scripts, Portal & API
log_step "STEP 3/6: Deploying FR Router Setup files & permissions..."
mkdir -p "$FR_DIR/scripts" "$FR_DIR/db" "$FR_DIR/uci_backup" "$PORTAL_DIR" "/www/api"
chmod 755 "$FR_DIR/scripts/"*.sh 2>/dev/null || true
chmod 755 "$API_CGI" 2>/dev/null || true

# 4. Initialize Persistent SQLite Database
log_step "STEP 4/6: Initializing persistent SQLite database ($DB_PATH)..."
if [ ! -f "$DB_PATH" ]; then
    sqlite3 "$DB_PATH" < "$FR_DIR/db/schema.sql"
else
    # Ensure tables exist on upgrade without wiping customer/admin data
    sqlite3 "$DB_PATH" < "$FR_DIR/db/schema.sql"
fi

# Escape SQL single quotes safely
esc_sql() {
    printf '%s' "$1" | sed "s/'/''/g"
}

SAFE_RNAME="$(esc_sql "$ROUTER_NAME")"
sqlite3 "$DB_PATH" "INSERT OR REPLACE INTO router_settings (key, value) VALUES ('router_name', '$SAFE_RNAME');"

if [ -n "$ADMIN_PASS_HASH" ] && [ -n "$ADMIN_TOKEN" ]; then
    SAFE_USER="$(esc_sql "$ADMIN_USER")"
    SAFE_HASH="$(esc_sql "$ADMIN_PASS_HASH")"
    SAFE_TOK="$(esc_sql "$ADMIN_TOKEN")"
    sqlite3 "$DB_PATH" "
        INSERT OR IGNORE INTO admins (username, password_hash, role, api_token, is_active)
        VALUES ('$SAFE_USER', '$SAFE_HASH', 'super_admin', '$SAFE_TOK', 1);
        UPDATE admins SET api_token = '$SAFE_TOK' WHERE username = '$SAFE_USER';
    "
fi

# 5. Configure uhttpd (Port 8080 API + Captive Portal), Open Wi-Fi & openNDS
log_step "STEP 5/6: Configuring uhttpd (8080), Open Wi-Fi & openNDS captive portal..."

# Configure dedicated uhttpd instance for FR Router Setup on port 8080
uci -q delete uhttpd.fr_router || true
uci set uhttpd.fr_router=uhttpd
uci add_list uhttpd.fr_router.listen_http='0.0.0.0:8080'
uci set uhttpd.fr_router.home="$PORTAL_DIR"
uci set uhttpd.fr_router.cgi_prefix='/api'
uci set uhttpd.fr_router.script_timeout='60'
uci set uhttpd.fr_router.network_timeout='30'
uci set uhttpd.fr_router.rfc1918_filter='0'
uci set uhttpd.fr_router.index_page='index.html'
uci set uhttpd.fr_router.error_page='/index.html'
uci commit uhttpd
/etc/init.d/uhttpd restart

# Configure Open Wi-Fi (no password) on all AP interfaces
for idx in 0 1 2 3; do
    mode="$(uci -q get wireless.@wifi-iface[$idx].mode || true)"
    if [ "$mode" = "ap" ]; then
        uci set "wireless.@wifi-iface[$idx].ssid=$ROUTER_NAME"
        uci set "wireless.@wifi-iface[$idx].encryption=none"
        uci -q delete "wireless.@wifi-iface[$idx].key" || true
        uci set "wireless.@wifi-iface[$idx].disabled=0"
    fi
done
uci commit wireless
wifi reload >/dev/null 2>&1 || true

# Configure openNDS to redirect unauthenticated traffic to FR Router Setup portal
LAN_IP="$(uci -q get network.lan.ipaddr || echo '192.168.1.1')"
uci set opennds.@opennds[0].enabled='1'
uci set opennds.@opennds[0].gatewayinterface='br-lan'
uci set opennds.@opennds[0].gatewayname='FR Router Setup'
uci set opennds.@opennds[0].fasport='8080'
uci set opennds.@opennds[0].faspath='/index.html'
uci set opennds.@opennds[0].fas_secure_enabled='0'
uci set opennds.@opennds[0].sessiontimeout='0'
uci set opennds.@opennds[0].preauthidletimeout='30'
uci set opennds.@opennds[0].authidletimeout='1440'
uci set opennds.@opennds[0].checkinterval='60'
# Allow access to router's own portal & API port 8080 without auth
uci -q delete opennds.@opennds[0].walledgarden_fqdn_list || true
uci -q delete opennds.@opennds[0].users_to_router || true
uci add_list opennds.@opennds[0].users_to_router="allow tcp port 8080"
uci add_list opennds.@opennds[0].users_to_router="allow tcp port 53"
uci add_list opennds.@opennds[0].users_to_router="allow udp port 53"
uci add_list opennds.@opennds[0].users_to_router="allow udp port 67"
uci commit opennds
/etc/init.d/opennds enable
/etc/init.d/opennds restart

# 6. Enable Traffic Shaping & 1-Minute Cron Auto-Expiry
log_step "STEP 6/6: Initializing tc/nftables & 1-minute auto-expiry cron..."
"$FR_DIR/scripts/fr-traffic.sh" init || true

CRON_FILE="/etc/crontabs/root"
touch "$CRON_FILE"
if ! grep -q "fr-cron.sh" "$CRON_FILE"; then
    echo "* * * * * $FR_DIR/scripts/fr-cron.sh" >> "$CRON_FILE"
fi
/etc/init.d/cron enable
/etc/init.d/cron restart

log_step "DONE! FR Router Setup is active on http://${LAN_IP}:8080"

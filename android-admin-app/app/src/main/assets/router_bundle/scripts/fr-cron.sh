#!/bin/sh
# FR Router Setup - 1-Minute Auto-Expiry & Data Quota Enforcement Cron
# Runs via /etc/crontabs/root: * * * * * /etc/fr-router/scripts/fr-cron.sh

set -u

DB_PATH="${FR_DB_PATH:-/etc/fr-router/fr_router.db}"
TRAFFIC_SH="${FR_TRAFFIC_SH:-/etc/fr-router/scripts/fr-traffic.sh}"
LOCK_DIR="/var/run/fr-cron.lock"

[ -f "$DB_PATH" ] || exit 0
command -v sqlite3 >/dev/null 2>&1 || exit 0

if ! mkdir "$LOCK_DIR" 2>/dev/null; then
    exit 0
fi
trap 'rmdir "$LOCK_DIR" 2>/dev/null || true' EXIT

# Fetch active users: id|mac|ip|data_limit_mb|data_used_mb|expired_flag
sqlite3 -separator '|' "$DB_PATH" "
    SELECT id, mac_address, COALESCE(ip_address,''), data_limit_mb, data_used_mb,
           CASE WHEN datetime('now') >= datetime(expires_at) THEN 1 ELSE 0 END
    FROM users
    WHERE status = 'active';
" | while IFS='|' read -r uid mac ip limit_mb prev_used_mb time_expired; do
    [ -z "$uid" ] && continue

    # Resolve IP from ARP table if not recorded yet
    if [ -z "$ip" ] && [ -n "$mac" ]; then
        ip="$(awk -v m="$mac" 'tolower($4)==tolower(m){print $1; exit}' /proc/net/arp 2>/dev/null || true)"
        if [ -n "$ip" ]; then
            sqlite3 "$DB_PATH" "UPDATE users SET ip_address = '$ip' WHERE id = $uid;"
        fi
    fi

    live_mb=0
    if [ -n "$ip" ] && [ -x "$TRAFFIC_SH" ]; then
        live_mb="$("$TRAFFIC_SH" usage "$ip" 2>/dev/null || echo 0)"
    fi

    total_mb="$prev_used_mb"
    if [ "$live_mb" -gt "$prev_used_mb" ] 2>/dev/null; then
        total_mb="$live_mb"
        sqlite3 "$DB_PATH" "UPDATE users SET data_used_mb = $total_mb WHERE id = $uid;"
    fi

    quota_expired=0
    if [ "${limit_mb:-0}" -gt 0 ] 2>/dev/null && [ "${total_mb:-0}" -ge "$limit_mb" ] 2>/dev/null; then
        quota_expired=1
    fi

    if [ "$time_expired" = "1" ] || [ "$quota_expired" = "1" ]; then
        sqlite3 "$DB_PATH" "UPDATE users SET status = 'expired' WHERE id = $uid;"
        if [ -x "$TRAFFIC_SH" ]; then
            "$TRAFFIC_SH" deauth "$mac" "$ip"
        fi
        logger -t fr-cron "Auto-expired user id=$uid mac=$mac time_exp=$time_expired quota_exp=$quota_expired" 2>/dev/null || true
    fi
done

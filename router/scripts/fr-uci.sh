#!/bin/sh
# FR Router Setup - Sanitized UCI Network & WiFi Setup with 15s Rollback Guard
# POSIX / OpenWrt ash compatible

set -u

BACKUP_DIR="/etc/fr-router/uci_backup"
CONFIRM_FLAG="/var/run/fr_uci_confirm"
DB_PATH="${FR_DB_PATH:-/etc/fr-router/fr_router.db}"

die() {
    echo "ERROR: $*" >&2
    exit 1
}

is_safe_token() {
    # Only allow A-Z a-z 0-9 . _ @ -
    printf '%s' "$1" | grep -Eq '^[A-Za-z0-9._@-]{1,64}$'
}

is_safe_pass() {
    val="$1"
    [ -n "$val" ] && [ "${#val}" -le 64 ] || return 1
    # Reject control characters, newlines, single quotes, backticks, $
    ! printf '%s' "$val" | grep -Eq "['\$\`\\\\\r\n]"
}

is_safe_ssid() {
    val="$1"
    [ -n "$val" ] && [ "${#val}" -le 32 ] || return 1
    ! printf '%s' "$val" | grep -Eq "[\$\`\\\\\r\n]"
}

is_safe_hostname() {
    printf '%s' "$1" | grep -Eq '^[A-Za-z0-9-]{1,32}$'
}

backup_uci() {
    mkdir -p "$BACKUP_DIR"
    cp /etc/config/network "$BACKUP_DIR/network.bak" 2>/dev/null || true
    cp /etc/config/wireless "$BACKUP_DIR/wireless.bak" 2>/dev/null || true
    cp /etc/config/system "$BACKUP_DIR/system.bak" 2>/dev/null || true
}

restore_uci() {
    [ -f "$BACKUP_DIR/network.bak" ] && cp "$BACKUP_DIR/network.bak" /etc/config/network
    [ -f "$BACKUP_DIR/wireless.bak" ] && cp "$BACKUP_DIR/wireless.bak" /etc/config/wireless
    [ -f "$BACKUP_DIR/system.bak" ] && cp "$BACKUP_DIR/system.bak" /etc/config/system
    /etc/init.d/network reload 2>/dev/null || true
    wifi reload 2>/dev/null || true
    /etc/init.d/system reload 2>/dev/null || true
    logger -t fr-uci "Rolled back UCI configuration after 15s unconfirmed window" 2>/dev/null || true
}

apply_network() {
    wan_mode="${1:-}"
    pppoe_user="${2:-}"
    pppoe_pass="${3:-}"
    wifi_ssid="${4:-}"
    hostname_val="${5:-}"
    auto_confirm="${6:-1}"

    case "$wan_mode" in
        dhcp|pppoe) ;;
        *) die "Invalid wan_mode: must be dhcp or pppoe" ;;
    esac

    if [ "$wan_mode" = "pppoe" ]; then
        is_safe_token "$pppoe_user" || die "Invalid PPPoE username"
        is_safe_pass "$pppoe_pass" || die "Invalid PPPoE password"
    fi

    if [ -n "$wifi_ssid" ]; then
        is_safe_ssid "$wifi_ssid" || die "Invalid WiFi SSID"
    fi

    if [ -n "$hostname_val" ]; then
        is_safe_hostname "$hostname_val" || die "Invalid hostname"
    fi

    backup_uci
    rm -f "$CONFIRM_FLAG"

    if command -v uci >/dev/null 2>&1; then
        if [ "$wan_mode" = "pppoe" ]; then
            uci set network.wan.proto='pppoe'
            uci set network.wan.username="$pppoe_user"
            uci set network.wan.password="$pppoe_pass"
        else
            uci set network.wan.proto='dhcp'
            uci -q delete network.wan.username || true
            uci -q delete network.wan.password || true
        fi
        uci commit network

        if [ -n "$wifi_ssid" ]; then
            # Update all AP wifi-iface sections while keeping encryption='none' (Open WiFi)
            for idx in 0 1 2 3; do
                mode="$(uci -q get wireless.@wifi-iface[$idx].mode || true)"
                if [ "$mode" = "ap" ]; then
                    uci set "wireless.@wifi-iface[$idx].ssid=$wifi_ssid"
                    uci set "wireless.@wifi-iface[$idx].encryption=none"
                    uci -q delete "wireless.@wifi-iface[$idx].key" || true
                fi
            done
            uci commit wireless
        fi

        if [ -n "$hostname_val" ]; then
            uci set "system.@system[0].hostname=$hostname_val"
            uci commit system
        fi

        /etc/init.d/network reload >/dev/null 2>&1 || true
        [ -n "$wifi_ssid" ] && wifi reload >/dev/null 2>&1 || true
        [ -n "$hostname_val" ] && /etc/init.d/system reload >/dev/null 2>&1 || true

        # 15-second connectivity rollback guard
        (
            sleep 15
            if [ ! -f "$CONFIRM_FLAG" ]; then
                # Verify LAN interface & uhttpd are still healthy
                lan_up=0
                if ubus call network.interface.lan status 2>/dev/null | grep -q '"up": true'; then
                    lan_up=1
                fi
                if [ "$lan_up" -eq 0 ] || ! pgrep uhttpd >/dev/null 2>&1; then
                    restore_uci
                fi
            fi
        ) >/dev/null 2>&1 &
    fi

    [ "$auto_confirm" = "1" ] && touch "$CONFIRM_FLAG" 2>/dev/null || true
    echo "OK"
}

case "${1:-}" in
    apply)
        apply_network "${2:-}" "${3:-}" "${4:-}" "${5:-}" "${6:-}" "${7:-1}"
        ;;
    confirm)
        touch "$CONFIRM_FLAG"
        echo "CONFIRMED"
        ;;
    rollback)
        restore_uci
        echo "ROLLED_BACK"
        ;;
    *)
        echo "Usage: $0 {apply <dhcp|pppoe> <user> <pass> <ssid> <hostname> [auto_confirm]|confirm|rollback}" >&2
        exit 1
        ;;
esac

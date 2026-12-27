#!/bin/sh
# FR Router Setup - Built-in WireGuard Hub/Spoke & Peer Management on OpenWrt
# POSIX / OpenWrt ash compatible

set -u

WG_IF="wg0"

die() {
    echo "ERROR: $*" >&2
    exit 1
}

is_b64_key() {
    printf '%s' "$1" | grep -Eq '^[A-Za-z0-9+/]{42,44}=?$'
}

is_cidr() {
    printf '%s' "$1" | grep -Eq '^[0-9]{1,3}(\.[0-9]{1,3}){3}/[0-9]{1,2}$'
}

is_host() {
    printf '%s' "$1" | grep -Eq '^[A-Za-z0-9._-]{1,128}$'
}

ensure_firewall_wg() {
    port="${1:-51820}"
    command -v uci >/dev/null 2>&1 || return 0

    # Add wg0 to lan firewall zone so VPN admins/spokes can access router API & portal
    lan_nets="$(uci -q get firewall.@zone[0].network || true)"
    if ! printf '%s' "$lan_nets" | grep -qw "$WG_IF"; then
        uci add_list "firewall.@zone[0].network=$WG_IF"
    fi

    # Ensure UDP 51820 input rule on wan
    if ! uci show firewall 2>/dev/null | grep -q "Allow-FR-WireGuard"; then
        sec="$(uci add firewall rule)"
        uci set "firewall.${sec}.name=Allow-FR-WireGuard"
        uci set "firewall.${sec}.src=wan"
        uci set "firewall.${sec}.proto=udp"
        uci set "firewall.${sec}.dest_port=$port"
        uci set "firewall.${sec}.target=ACCEPT"
    fi
    uci commit firewall
    /etc/init.d/firewall reload >/dev/null 2>&1 || true
}

setup_hub() {
    priv_key="$1"
    ip_cidr="${2:-10.8.0.1/24}"
    listen_port="${3:-51820}"

    is_b64_key "$priv_key" || die "Invalid WireGuard private key"
    is_cidr "$ip_cidr" || die "Invalid IP CIDR"
    printf '%s' "$listen_port" | grep -Eq '^[0-9]{1,5}$' || die "Invalid port"

    if command -v uci >/dev/null 2>&1; then
        uci -q delete "network.$WG_IF" || true
        uci set "network.$WG_IF=interface"
        uci set "network.$WG_IF.proto=wireguard"
        uci set "network.$WG_IF.private_key=$priv_key"
        uci set "network.$WG_IF.listen_port=$listen_port"
        uci add_list "network.$WG_IF.addresses=$ip_cidr"
        uci commit network
        ensure_firewall_wg "$listen_port"
        ifdown "$WG_IF" >/dev/null 2>&1 || true
        ifup "$WG_IF" >/dev/null 2>&1 || true
    fi
    echo "HUB_READY"
}

setup_spoke() {
    priv_key="$1"
    ip_cidr="$2"
    hub_pubkey="$3"
    hub_host="$4"
    hub_port="${5:-51820}"

    is_b64_key "$priv_key" || die "Invalid WireGuard private key"
    is_b64_key "$hub_pubkey" || die "Invalid Hub public key"
    is_cidr "$ip_cidr" || die "Invalid spoke IP CIDR"
    is_host "$hub_host" || die "Invalid hub endpoint host"
    printf '%s' "$hub_port" | grep -Eq '^[0-9]{1,5}$' || die "Invalid hub port"

    if command -v uci >/dev/null 2>&1; then
        uci -q delete "network.$WG_IF" || true
        # Remove old peers for wg0
        while uci -q delete "network.@wireguard_${WG_IF}[0]" >/dev/null 2>&1; do :; done

        uci set "network.$WG_IF=interface"
        uci set "network.$WG_IF.proto=wireguard"
        uci set "network.$WG_IF.private_key=$priv_key"
        uci add_list "network.$WG_IF.addresses=$ip_cidr"

        psec="$(uci add network "wireguard_${WG_IF}")"
        uci set "network.${psec}.public_key=$hub_pubkey"
        uci set "network.${psec}.endpoint_host=$hub_host"
        uci set "network.${psec}.endpoint_port=$hub_port"
        uci set "network.${psec}.persistent_keepalive=25"
        uci set "network.${psec}.route_allowed_ips=1"
        uci add_list "network.${psec}.allowed_ips=10.8.0.0/24"
        uci commit network
        ensure_firewall_wg "$hub_port"
        ifdown "$WG_IF" >/dev/null 2>&1 || true
        ifup "$WG_IF" >/dev/null 2>&1 || true
    fi
    echo "SPOKE_READY"
}

add_peer() {
    pub_key="$1"
    allowed_ip="$2"
    desc="${3:-peer}"

    is_b64_key "$pub_key" || die "Invalid peer public key"
    is_cidr "$allowed_ip" || die "Invalid allowed IP CIDR"

    if command -v uci >/dev/null 2>&1; then
        # Remove duplicate section with same public key if exists
        idx=0
        while pk="$(uci -q get "network.@wireguard_${WG_IF}[$idx].public_key" 2>/dev/null)"; do
            if [ "$pk" = "$pub_key" ]; then
                uci delete "network.@wireguard_${WG_IF}[$idx]"
                break
            fi
            idx=$((idx + 1))
        done

        psec="$(uci add network "wireguard_${WG_IF}")"
        uci set "network.${psec}.public_key=$pub_key"
        uci set "network.${psec}.description=$desc"
        uci set "network.${psec}.route_allowed_ips=1"
        uci add_list "network.${psec}.allowed_ips=$allowed_ip"
        uci commit network
    fi

    if command -v wg >/dev/null 2>&1; then
        wg set "$WG_IF" peer "$pub_key" allowed-ips "$allowed_ip" 2>/dev/null || true
    fi
    echo "PEER_ADDED"
}

remove_peer() {
    pub_key="$1"
    is_b64_key "$pub_key" || die "Invalid peer public key"

    if command -v uci >/dev/null 2>&1; then
        idx=0
        while pk="$(uci -q get "network.@wireguard_${WG_IF}[$idx].public_key" 2>/dev/null)"; do
            if [ "$pk" = "$pub_key" ]; then
                uci delete "network.@wireguard_${WG_IF}[$idx]"
                uci commit network
                break
            fi
            idx=$((idx + 1))
        done
    fi

    if command -v wg >/dev/null 2>&1; then
        wg set "$WG_IF" peer "$pub_key" remove 2>/dev/null || true
    fi
    echo "PEER_REMOVED"
}

gen_keypair() {
    if command -v wg >/dev/null 2>&1; then
        priv="$(wg genkey)"
        pub="$(printf '%s' "$priv" | wg pubkey)"
        printf '%s|%s\n' "$priv" "$pub"
    else
        die "wg binary not found"
    fi
}

status_dump() {
    if command -v wg >/dev/null 2>&1; then
        wg show "$WG_IF" dump 2>/dev/null || true
    fi
}

case "${1:-}" in
    setup-hub)
        setup_hub "${2:-}" "${3:-10.8.0.1/24}" "${4:-51820}"
        ;;
    setup-spoke)
        setup_spoke "${2:-}" "${3:-}" "${4:-}" "${5:-}" "${6:-51820}"
        ;;
    add-peer)
        add_peer "${2:-}" "${3:-}" "${4:-peer}"
        ;;
    remove-peer)
        remove_peer "${2:-}"
        ;;
    genkey)
        gen_keypair
        ;;
    status)
        status_dump
        ;;
    *)
        echo "Usage: $0 {setup-hub|setup-spoke|add-peer|remove-peer|genkey|status}" >&2
        exit 1
        ;;
esac

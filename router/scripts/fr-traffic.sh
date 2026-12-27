#!/bin/sh
# FR Router Setup - Traffic Control, openNDS Auth, nftables Quota & tc Speed Shaping
# POSIX / OpenWrt ash compatible

set -u

LAN_IF="${FR_LAN_IF:-br-lan}"
IFB_IF="${FR_IFB_IF:-ifb0}"
NFT_TABLE="fr_router"

log_msg() {
    logger -t fr-traffic "$*" 2>/dev/null || echo "[fr-traffic] $*" >&2
}

ip_to_mark() {
    ip="$1"
    # Derive deterministic 16-bit class minor id from last two octets (10..65000)
    o3="$(printf '%s' "$ip" | awk -F. '{print ($3+0)}')"
    o4="$(printf '%s' "$ip" | awk -F. '{print ($4+0)}')"
    id=$(( (o3 * 256 + o4) % 60000 + 10 ))
    printf '%d' "$id"
}

init_shaping() {
    # Ensure nftables table and accounting chains exist
    if command -v nft >/dev/null 2>&1; then
        nft list table inet "$NFT_TABLE" >/dev/null 2>&1 || nft add table inet "$NFT_TABLE"
        nft list chain inet "$NFT_TABLE" forward_acct >/dev/null 2>&1 || \
            nft add chain inet "$NFT_TABLE" forward_acct '{ type filter hook forward priority 0; policy accept; }'
        nft list set inet "$NFT_TABLE" blocked_macs >/dev/null 2>&1 || \
            nft add set inet "$NFT_TABLE" blocked_macs '{ type ether_addr; }'
        if ! nft list chain inet "$NFT_TABLE" forward_acct | grep -q '@blocked_macs'; then
            nft insert rule inet "$NFT_TABLE" forward_acct ether saddr @blocked_macs drop 2>/dev/null || true
        fi
    fi

    # Setup tc root HTB on LAN (download to client) and IFB0 (upload from client)
    if command -v tc >/dev/null 2>&1 && ip link show "$LAN_IF" >/dev/null 2>&1; then
        if ! tc qdisc show dev "$LAN_IF" | grep -q "htb 1:"; then
            tc qdisc del dev "$LAN_IF" root 2>/dev/null || true
            tc qdisc add dev "$LAN_IF" root handle 1: htb default 9999
            tc class add dev "$LAN_IF" parent 1: classid 1:1 htb rate 1000mbit ceil 1000mbit
            tc class add dev "$LAN_IF" parent 1:1 classid 1:9999 htb rate 50mbit ceil 1000mbit
        fi

        # Ingress redirect for upload shaping
        if ip link show "$IFB_IF" >/dev/null 2>&1 || modprobe ifb numifbs=1 2>/dev/null; then
            ip link set dev "$IFB_IF" up 2>/dev/null || true
            if ! tc qdisc show dev "$LAN_IF" | grep -q "ingress"; then
                tc qdisc add dev "$LAN_IF" handle ffff: ingress 2>/dev/null || true
                tc filter add dev "$LAN_IF" parent ffff: protocol ip u32 match u32 0 0 action mirred egress redirect dev "$IFB_IF" 2>/dev/null || true
            fi
            if ! tc qdisc show dev "$IFB_IF" | grep -q "htb 2:"; then
                tc qdisc del dev "$IFB_IF" root 2>/dev/null || true
                tc qdisc add dev "$IFB_IF" root handle 2: htb default 9999 2>/dev/null || true
                tc class add dev "$IFB_IF" parent 2: classid 2:1 htb rate 1000mbit ceil 1000mbit 2>/dev/null || true
                tc class add dev "$IFB_IF" parent 2:1 classid 2:9999 htb rate 50mbit ceil 1000mbit 2>/dev/null || true
            fi
        fi
    fi
}

clear_ip_tc() {
    ip="$1"
    [ -z "$ip" ] && return 0
    command -v tc >/dev/null 2>&1 || return 0
    cid="$(ip_to_mark "$ip")"

    # Remove filters matching classid 1:$cid and 2:$cid
    tc filter show dev "$LAN_IF" parent 1: 2>/dev/null | awk -v t="1:$cid" '/pref/ {p=$5} $0 ~ t {print p}' | while read -r pref; do
        [ -n "$pref" ] && tc filter del dev "$LAN_IF" parent 1: pref "$pref" 2>/dev/null || true
    done
    tc class del dev "$LAN_IF" classid "1:$cid" 2>/dev/null || true

    if ip link show "$IFB_IF" >/dev/null 2>&1; then
        tc filter show dev "$IFB_IF" parent 2: 2>/dev/null | awk -v t="2:$cid" '/pref/ {p=$5} $0 ~ t {print p}' | while read -r pref; do
            [ -n "$pref" ] && tc filter del dev "$IFB_IF" parent 2: pref "$pref" 2>/dev/null || true
        done
        tc class del dev "$IFB_IF" classid "2:$cid" 2>/dev/null || true
    fi
}

auth_client() {
    mac="$1"
    ip="$2"
    down_kbps="${3:-5120}"
    up_kbps="${4:-2048}"

    init_shaping

    # Unblock MAC in nftables if previously blocked
    if command -v nft >/dev/null 2>&1 && [ -n "$mac" ]; then
        nft delete element inet "$NFT_TABLE" blocked_macs "{ $mac }" 2>/dev/null || true
    fi

    # Authorize in openNDS
    if command -v ndsctl >/dev/null 2>&1 && [ -n "$mac" ]; then
        ndsctl auth "$mac" >/dev/null 2>&1 || log_msg "ndsctl auth pending/unavailable for $mac"
    fi

    # Resolve IP from ARP / DHCP leases if missing
    if [ -z "$ip" ] && [ -n "$mac" ]; then
        ip="$(awk -v m="$mac" 'tolower($4)==tolower(m){print $1; exit}' /proc/net/arp 2>/dev/null || true)"
    fi

    if [ -n "$ip" ]; then
        # Add nftables byte counter rules for IP (download & upload)
        if command -v nft >/dev/null 2>&1; then
            if ! nft list chain inet "$NFT_TABLE" forward_acct | grep -q "ip daddr $ip "; then
                nft add rule inet "$NFT_TABLE" forward_acct ip daddr "$ip" counter comment "\"fr_down_$ip\"" 2>/dev/null || true
            fi
            if ! nft list chain inet "$NFT_TABLE" forward_acct | grep -q "ip saddr $ip "; then
                nft add rule inet "$NFT_TABLE" forward_acct ip saddr "$ip" counter comment "\"fr_up_$ip\"" 2>/dev/null || true
            fi
        fi

        # Apply tc speed shaping
        if command -v tc >/dev/null 2>&1 && ip link show "$LAN_IF" >/dev/null 2>&1; then
            clear_ip_tc "$ip"
            cid="$(ip_to_mark "$ip")"
            [ "$down_kbps" -lt 64 ] 2>/dev/null && down_kbps=64
            [ "$up_kbps" -lt 64 ] 2>/dev/null && up_kbps=64

            tc class add dev "$LAN_IF" parent 1:1 classid "1:$cid" htb rate "${down_kbps}kbit" ceil "${down_kbps}kbit" 2>/dev/null || true
            tc filter add dev "$LAN_IF" protocol ip parent 1:0 prio 1 u32 match ip dst "${ip}/32" flowid "1:$cid" 2>/dev/null || true

            if ip link show "$IFB_IF" >/dev/null 2>&1; then
                tc class add dev "$IFB_IF" parent 2:1 classid "2:$cid" htb rate "${up_kbps}kbit" ceil "${up_kbps}kbit" 2>/dev/null || true
                tc filter add dev "$IFB_IF" protocol ip parent 2:0 prio 1 u32 match ip src "${ip}/32" flowid "2:$cid" 2>/dev/null || true
            fi
        fi
    fi

    log_msg "Authorized mac=$mac ip=$ip down=${down_kbps}kbps up=${up_kbps}kbps"
}

deauth_client() {
    mac="$1"
    ip="${2:-}"
    block_flag="${3:-0}"

    if command -v ndsctl >/dev/null 2>&1 && [ -n "$mac" ]; then
        ndsctl deauth "$mac" >/dev/null 2>&1 || true
    fi

    if [ "$block_flag" = "1" ] && command -v nft >/dev/null 2>&1 && [ -n "$mac" ]; then
        nft add element inet "$NFT_TABLE" blocked_macs "{ $mac }" 2>/dev/null || true
    fi

    if [ -n "$ip" ]; then
        clear_ip_tc "$ip"
        if command -v nft >/dev/null 2>&1; then
            nft -a list chain inet "$NFT_TABLE" forward_acct 2>/dev/null | \
                awk -v d="fr_down_$ip" -v u="fr_up_$ip" '($0 ~ d || $0 ~ u) {print $NF}' | \
                while read -r handle; do
                    [ -n "$handle" ] && nft delete rule inet "$NFT_TABLE" forward_acct handle "$handle" 2>/dev/null || true
                done
        fi
    fi

    log_msg "Deauthorized mac=$mac ip=$ip block=$block_flag"
}

usage_mb() {
    ip="$1"
    if [ -z "$ip" ] || ! command -v nft >/dev/null 2>&1; then
        echo "0"
        return 0
    fi
    bytes="$(nft list chain inet "$NFT_TABLE" forward_acct 2>/dev/null | \
        awk -v d="fr_down_$ip" -v u="fr_up_$ip" '
            ($0 ~ d || $0 ~ u) {
                for (i=1; i<=NF; i++) {
                    if ($i == "bytes") { sum += $(i+1) }
                }
            }
            END { printf "%.0f", sum }
        ')"
    bytes="${bytes:-0}"
    echo $(( bytes / 1048576 ))
}

case "${1:-}" in
    init)
        init_shaping
        ;;
    auth)
        auth_client "${2:-}" "${3:-}" "${4:-5120}" "${5:-2048}"
        ;;
    deauth)
        deauth_client "${2:-}" "${3:-}" "0"
        ;;
    block)
        deauth_client "${2:-}" "${3:-}" "1"
        ;;
    usage)
        usage_mb "${2:-}"
        ;;
    *)
        echo "Usage: $0 {init|auth <mac> <ip> <down_kbps> <up_kbps>|deauth <mac> [ip]|block <mac> [ip]|usage <ip>}" >&2
        exit 1
        ;;
esac

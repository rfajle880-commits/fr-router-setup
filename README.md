# FR Router Setup (এফ আর রাউটার সেটআপ)

সার্ভার-ফ্রি (অন-রাউটার), আনলিমিটেড ও অটোমেশন-সমৃদ্ধ মাল্টি-রাউটার ওয়াইফাই হটস্পট বিলিং ও ম্যানেজমেন্ট সিস্টেম।

## মূল বৈশিষ্ট্য
- **শূন্য মাসিক সার্ভার খরচ:** প্রতিটি OpenWrt রাউটার নিজেই `uhttpd` + `Lua` REST API (`:8080/api/v1`) + `SQLite3` (`fr_router.db`) + `openNDS` ক্যাপটিভ পোর্টাল চালায়।
- **সফটওয়্যার লেভেলে আনলিমিটেড:** আনলিমিটেড অ্যাডমিন (QR Access Sharing), আনলিমিটেড রাউটার লিংক, আনলিমিটেড কাস্টমার, ভাউচার ও প্যাকেজ।
- **৭টি বিল্ট-ইন অ্যাডমিন অটোমেশন:**
  1. One-Click SSH/SFTP Auto-Installer (`SshInstaller.kt` + `install.sh`)
  2. Auto-Register & 1-Click Config Backup/Clone (`/admin/config/export`, `/import`)
  3. Router Model & Compatibility Checker (`router-models.json`)
  4. Auto-Apply Network Setup (PPPoE / DHCP / Open WiFi SSID via `uci` + 15s rollback guard + OpenWrt LuCI shortcut)
  5. One-Click Payment Approval (`openNDS` + `nftables` + `tc` speed shaping + 1-min `cron` auto-expiry)
  6. Bulk Voucher Auto-Generator + Duplicate TrxID Guard
  7. Live Multi-Router Health Monitor + Built-in WireGuard Remote VPN (`com.wireguard.android:tunnel`)

## ডিরেক্টরি কাঠামো
- `router/` — OpenWrt স্ক্রিপ্ট, Lua REST API, SQLite স্কিমা, ক্যাপটিভ পোর্টাল ও মডেল ডাটাবেস
- `android-user-app/` — কাস্টমার অ্যাপ (`FR Router Setup`)
- `android-admin-app/` — অ্যাডমিন অ্যাপ (`FR Router Setup - Admin`) WireGuard ও SSH সহ
- `tests/` — লোকাল API ও স্ক্রিপ্ট ইন্টিগ্রেশন টেস্ট স্যুট
- `.github/workflows/build-apks.yml` — অটোমেটেড APK বিল্ড ও রিলিজ পাইপলাইন

## লোকাল টেস্ট চালানো
```sh
python3 tests/test_router_api.py
```

#!/usr/bin/env python3
"""
Generate a Practical Screen-by-Screen HD Bengali Guide Video (1280x720 MP4)
Shows realistic FR Router Setup app phone screens with highlighted TAP pointers,
inputs, and step-by-step bn-BD neural voiceover.
"""
import asyncio
import os
import shutil
import subprocess
import sys
import tempfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT_MP4 = sys.argv[1] if len(sys.argv) > 1 else os.path.join(ROOT, "FR-Router-Setup-Bangla-Guide.mp4")

SCENES = [
    {
        "id": "01_start_rule",
        "badge": "PART 1 / 8",
        "title": "অ্যাপ খোলার পর প্রথম কাজ (গুরুত্বপূর্ণ!)",
        "tip": "সতর্কতা: শুরুতে ওপরের VPN সুইচে চাপবেন না! আগে রাউটারের Wi-Fi-তে কানেক্ট থাকুন।",
        "narration": "অ্যাপ খোলার পরই ওপরের ভিপিএন সুইচ অন করবেন না। রাউটার যুক্ত না থাকলে সেটি আপনাকে ওয়্যারগার্ড ট্যাবে নিয়ে যাবে। তাই প্রথমে ড্যাশবোর্ড থেকে একটি রাউটার যুক্ত করুন, অথবা নিচের ডেমো প্র্যাকটিস বাটনে চাপুন।",
        "steps": [
            ("১", "ওপরের VPN সুইচ শুরুতে OFF রাখুন"),
            ("২", "নতুন OpenWrt রাউটার হলে 'অটো-সেটআপ' বাটনে চাপুন"),
            ("৩", "রাউটার ছাড়াই শিখতে চাইলে 'Demo প্র্যাকটিস মোড' চাপুন"),
        ],
        "active_tab": 0,
        "vpn_on": False,
        "phone_html": """
          <div class="p-card">
            <div class="p-title">স্বাগতম! ১-২-৩ ধাপে শুরু করুন</div>
            <div class="p-muted">প্রথমে রাউটারের Wi-Fi-তে কানেক্ট থাকুন (VPN OFF)।</div>
            <div class="p-btn tap-ring" data-tap="1">১. নতুন OpenWrt রাউটার ১-ক্লিক SSH সেটআপ</div>
            <div class="p-btn-out">২. আগে থেকে সেটআপ করা রাউটার লিংক করুন</div>
            <div class="p-btn-out">৩. অন্য অ্যাডমিনের QR কোড স্ক্যান করুন</div>
            <div class="p-btn-tonal tap-ring-blue" data-tap="2">রাউটার ছাড়াই Demo প্র্যাকটিস মোড চালু করুন</div>
          </div>
          <div class="warn-float">⬆ শুরুতে উপরের VPN সুইচে চাপবেন না</div>
        """,
    },
    {
        "id": "02_ssh_setup",
        "badge": "PART 2 / 8",
        "title": "ধাপ ১: নতুন OpenWrt রাউটার ১-ক্লিক SSH সেটআপ",
        "tip": "Admin পাসওয়ার্ড অবশ্যই কমপক্ষে ৪ অক্ষরের হতে হবে।",
        "narration": "ধাপ এক: আপনার ফোনের ওয়াইফাই দিয়ে নতুন OpenWrt রাউটারে কানেক্ট হয়ে নিচের অটো-সেটআপ ট্যাবে যান। রাউটারের নাম, আইপি, রুট পাসওয়ার্ড এবং কমপক্ষে চার অক্ষরের নতুন অ্যাডমিন পাসওয়ার্ড লিখে সেটআপ বাটনে চাপুন।",
        "steps": [
            ("১", "নিচের ডানদিকের 'অটো-সেটআপ' ট্যাবে চাপুন"),
            ("২", "IP (192.168.1.1) ও OpenWrt Root Password লিখুন"),
            ("৩", "Super Admin Username ও ৪+ অক্ষরের Password দিন"),
            ("৪", "সবশেষে '১ ক্লিকে অটো-সেটআপ শুরু করুন' বাটনে চাপুন"),
        ],
        "active_tab": 3,
        "vpn_on": False,
        "phone_html": """
          <div class="p-tabs">
            <span class="p-tab-act">SSH অটো-সেটআপ</span>
            <span class="p-tab">কম্প্যাটিবিলিটি চেকার</span>
          </div>
          <div class="p-card">
            <div class="p-field"><label>রাউটারের নাম</label><div>FR Router - বাজার জোন</div></div>
            <div class="p-field"><label>রাউটার IP</label><div>192.168.1.1</div></div>
            <div class="p-field"><label>OpenWrt Root SSH Password</label><div>••••••••</div></div>
            <div class="p-field"><label>নতুন Super Admin Username</label><div>admin</div></div>
            <div class="p-field"><label>নতুন Super Admin Password</label><div>pass1234 (৪+ অক্ষর)</div></div>
            <div class="p-btn tap-ring" data-tap="TAP">১ ক্লিকে অটো-সেটআপ শুরু করুন</div>
          </div>
        """,
    },
    {
        "id": "03_dashboard_enter",
        "badge": "PART 3 / 8",
        "title": "ধাপ ২: ড্যাশবোর্ডে রাউটার হেলথ দেখা ও প্রবেশ করা",
        "tip": "রাউটার যুক্ত হলেই ড্যাশবোর্ডে ONLINE ব্যাজ, অ্যাক্টিভ ইউজার ও পেন্ডিং পেমেন্ট দেখাবে।",
        "narration": "সেটআপ শেষ হলে রাউটারটি অটোমেটিক ড্যাশবোর্ডে সেভ হয়ে যাবে। আপনি চাইলে রিফ্রেশ আইকনে চেপে সব রাউটারের অনলাইন স্ট্যাটাস, সিপিইউ ও ফ্ল্যাশ স্টোরেজ দেখতে পারবেন। এবার কার্ডের প্রবেশ করুন বাটনে চাপুন।",
        "steps": [
            ("১", "রাউটারের ONLINE স্ট্যাটাস, ইউজার ও পেন্ডিং সংখ্যা দেখুন"),
            ("২", "আরও রাউটার যোগ করতে 🔗 আইকন বা Scan QR ব্যবহার করুন"),
            ("৩", "রাউটার ম্যানেজ করতে কার্ডের 'প্রবেশ করুন' বাটনে চাপুন"),
        ],
        "active_tab": 0,
        "vpn_on": False,
        "phone_html": """
          <div class="p-toolbar">
            <span class="p-chip">+ SSH সেটআপ</span>
            <span class="p-chip-out">Scan QR</span>
            <span class="p-icon">🔗</span>
            <span class="p-icon">↻</span>
          </div>
          <div class="p-card p-card-selected">
            <div class="p-row">
              <div>
                <div class="p-title">FR Router - বাজার জোন</div>
                <div class="p-muted">http://192.168.1.1:8080/api/v1</div>
              </div>
              <span class="badge-on">ONLINE</span>
            </div>
            <div class="p-stat">অ্যাক্টিভ ইউজার: 12 • পেন্ডিং পেমেন্ট: 2 • CPU: 0.18</div>
            <div class="p-muted">RAM: 48/128 MB • Flash: 34%</div>
            <div class="p-row-end">
              <span class="txt-red">Remove</span>
              <span class="p-btn-sm tap-ring" data-tap="TAP">প্রবেশ করুন</span>
            </div>
          </div>
        """,
    },
    {
        "id": "04_customer_portal",
        "badge": "PART 4 / 8",
        "title": "ধাপ ৩: কাস্টমার ওপেন ওয়াইফাই ও বিকাশ/নগদ পেমেন্ট",
        "tip": "পাসওয়ার্ড ছাড়া ওয়াইফাইয়ে কানেক্ট করলেই কাস্টমারের ফোনে এই পেজ অটোমেটিক খুলবে।",
        "narration": "এবার কাস্টমার কীভাবে কানেক্ট করবে দেখুন। পাসওয়ার্ড ছাড়া ওয়াইফাইয়ে চাপলেই এই পেমেন্ট পেজ খুলবে। কাস্টমার প্যাকেজ বেছে নিয়ে বিকাশ বা নগদ নম্বর কপি করে টাকা পাঠাবে, তারপর নিজের মোবাইল নম্বর ও TrxID লিখে সাবমিট বাটনে চাপবে।",
        "steps": [
            ("১", "কাস্টমার প্যাকেজ কার্ড (১ দিন / ৭ দিন / ১ মাস) বেছে নেবে"),
            ("২", "bKash বা Nagad নম্বরের পাশে Copy চেপে টাকা পাঠাবে"),
            ("৩", "মোবাইল নম্বর ও TrxID লিখে 'পেমেন্ট সাবমিট করুন' চাপবে"),
        ],
        "active_tab": 1,
        "vpn_on": False,
        "is_portal": True,
        "phone_html": """
          <div class="portal-head">
            <div class="p-title" style="color:#fff">FR Router Setup</div>
            <div style="font-size:11px;color:#e0f2fe">এফ আর রাউটার সেটআপ • বাজার জোন</div>
          </div>
          <div class="portal-grid">
            <div class="pkg sel"><b>৭ দিন সুপার</b><span>৳100 • 10 Mbps</span></div>
            <div class="pkg"><b>১ মাস প্রো</b><span>৳300 • 20 Mbps</span></div>
          </div>
          <div class="p-card">
            <div class="p-row"><span class="p-muted">bKash: <b>01700000000</b></span><span class="copy-pill">Copy</span></div>
            <div class="p-field"><label>মোবাইল নম্বর</label><div>01711223344</div></div>
            <div class="p-field"><label>Transaction ID (TrxID)</label><div>BKA9X2M4P1</div></div>
            <div class="p-btn tap-ring" data-tap="TAP">পেমেন্ট সাবমিট করুন</div>
          </div>
        """,
    },
    {
        "id": "05_admin_approve",
        "badge": "PART 5 / 8",
        "title": "ধাপ ৪: অ্যাডমিন অ্যাপ থেকে ১-ক্লিকে পেমেন্ট Approve (OK)",
        "tip": "OK (Approve) চাপার কয়েক সেকেন্ডের মধ্যেই কাস্টমারের ইন্টারনেট ও স্পিড লিমিট চালু হবে।",
        "narration": "কাস্টমার পেমেন্ট সাবমিট করার পর আপনার অ্যাডমিন অ্যাপের কন্ট্রোল ট্যাবের পেমেন্ট সেকশনে রিকোয়েস্ট চলে আসবে। বিকাশ বা নগদ TrxID মিলিয়ে দেখে ওকে বা অ্যাপ্রুভ বাটনে চাপলেই সাথে সাথে কাস্টমারের ইন্টারনেট চালু হয়ে যাবে।",
        "steps": [
            ("১", "নিচের 'কন্ট্রোল' ট্যাবে গিয়ে 'পেমেন্ট' সাব-ট্যাবে থাকুন"),
            ("২", "কাস্টমারের মোবাইল নম্বর ও TrxID (BKA9X2M4P1) মিলিয়ে দেখুন"),
            ("৩", "'OK (Approve)' বাটনে চাপুন — ইন্টারনেট অটো চালু হবে"),
        ],
        "active_tab": 1,
        "vpn_on": False,
        "phone_html": """
          <div class="ws-head">FR Router - বাজার জোন</div>
          <div class="p-tabs">
            <span class="p-tab-act">পেমেন্ট (1)</span>
            <span class="p-tab">ইউজার</span>
            <span class="p-tab">ভাউচার</span>
            <span class="p-tab">নেটওয়ার্ক</span>
          </div>
          <div class="p-card">
            <div class="p-row">
              <b>BKASH • ৳100</b>
              <span style="color:#0f766e;font-weight:800">TrxID: BKA9X2M4P1</span>
            </div>
            <div class="p-muted">মোবাইল: 01711223344 • ৭ দিন সুপার</div>
            <div class="p-row" style="margin-top:8px;gap:8px">
              <span class="p-btn-sm tap-ring" style="flex:1;text-align:center" data-tap="OK">OK (Approve)</span>
              <span class="p-btn-out" style="flex:1;text-align:center;margin:0">Reject</span>
            </div>
          </div>
        """,
    },
    {
        "id": "06_voucher_network",
        "badge": "PART 6 / 8",
        "title": "ধাপ ৫: ভাউচার, ইউজার স্পিড ও PPPoE/WiFi সেটআপ",
        "tip": "নেটওয়ার্ক সেটিংসে সমস্যা হলে ১৫ সেকেন্ডের মধ্যে রাউটার নিজেই পূর্বের সেটিংসে ফিরে যাবে।",
        "narration": "কন্ট্রোল ট্যাবের ভেতর থেকেই সব কাজ করা যায়। ভাউচার ট্যাব থেকে একসাথে দশ বা একশটি কোড বানাতে পারবেন, ইউজার ট্যাব থেকে স্পিড বা ব্লক করা যাবে এবং নেটওয়ার্ক ট্যাব থেকে PPPoE, ওয়াইফাই নাম ও OpenWrt LuCI খুলতে পারবেন।",
        "steps": [
            ("১", "ভাউচার: প্যাকেজ সিলেক্ট করে সংখ্যা লিখে কোড তৈরি ও শেয়ার"),
            ("২", "ইউজার: স্পিড (Mbps), সময় (+1h) বাড়ানো অথবা Block/Unblock"),
            ("৩", "নেটওয়ার্ক/LuCI: PPPoE/DHCP ও ওপেন WiFi SSID পরিবর্তন"),
        ],
        "active_tab": 1,
        "vpn_on": False,
        "phone_html": """
          <div class="ws-head">FR Router - বাজার জোন</div>
          <div class="p-tabs">
            <span class="p-tab">পেমেন্ট</span>
            <span class="p-tab">ইউজার</span>
            <span class="p-tab">ভাউচার</span>
            <span class="p-tab-act">নেটওয়ার্ক/LuCI</span>
          </div>
          <div class="p-card">
            <div class="p-row" style="gap:6px;margin-bottom:6px">
              <span class="p-chip-out">Dynamic IP</span>
              <span class="p-chip">PPPoE</span>
            </div>
            <div class="p-field"><label>PPPoE Username</label><div>fr_isp_01@isp</div></div>
            <div class="p-field"><label>Open WiFi SSID</label><div>FR Router - বাজার জোন</div></div>
            <div class="p-btn tap-ring" data-tap="SAVE">Save & Apply (15s Rollback)</div>
            <div class="p-btn-out">🌐 Open OpenWrt LuCI</div>
          </div>
        """,
    },
    {
        "id": "07_admin_qr_clone",
        "badge": "PART 7 / 8",
        "title": "ধাপ ৬: আনলিমিটেড অ্যাডমিন QR ও কনফিগ ক্লোন",
        "tip": "Share QR স্ক্যান করে ২টি, ১০টি বা ৫০+ ফোনে একই রাউটার কন্ট্রোল করা যাবে।",
        "narration": "অন্য আরেকটি ফোনে অ্যাডমিন অ্যাপ চালাতে চাইলে কন্ট্রোল ট্যাবের অ্যাডমিন ও ক্লোন সেকশনে যান। নতুন অ্যাডমিন তৈরি করে Share QR বাটনে চাপুন এবং অন্য ফোনের ড্যাশবোর্ড থেকে Scan QR দিয়ে স্ক্যান করুন। এছাড়া এখান থেকেই এক ক্লিকে সেটিংস ক্লোন করা যায়।",
        "steps": [
            ("১", "'অ্যাডমিন ও ক্লোন' ট্যাবে গিয়ে নতুন Manager তৈরি করুন"),
            ("২", "'Share QR' বাটনে চাপুন — স্ক্রিনে এনক্রিপ্টেড QR আসবে"),
            ("৩", "অন্য ফোনে ড্যাশবোর্ডের 'Scan QR' দিয়ে স্ক্যান করলেই অ্যাক্সেস চালু"),
        ],
        "active_tab": 1,
        "vpn_on": False,
        "phone_html": """
          <div class="ws-head">FR Router - বাজার জোন</div>
          <div class="p-tabs">
            <span class="p-tab">ভাউচার</span>
            <span class="p-tab">প্যাকেজ</span>
            <span class="p-tab">নেটওয়ার্ক</span>
            <span class="p-tab-act">অ্যাডমিন ও ক্লোন</span>
          </div>
          <div class="p-card">
            <div class="p-row" style="gap:6px">
              <span class="p-btn-sm" style="flex:1;text-align:center">Backup Export</span>
              <span class="p-btn-out" style="flex:1;text-align:center;margin:0">Clone Here</span>
            </div>
          </div>
          <div class="p-card">
            <div class="p-row">
              <div><b>manager2 (manager)</b><div class="p-muted">Token: adm_9f41...</div></div>
              <span class="p-btn-sm tap-ring" data-tap="QR">Share QR</span>
            </div>
          </div>
        """,
    },
    {
        "id": "08_wireguard_vpn",
        "badge": "PART 8 / 8",
        "title": "ধাপ ৭: দূর থেকে মোবাইল ডাটায় WireGuard VPN চালু (সঠিক ক্রম)",
        "tip": "শুধুমাত্র ১টি মূল রাউটারে Real IP থাকলেই বাকি সব রাউটার ও ফোন যুক্ত হবে!",
        "narration": "দূর থেকে মোবাইল ডাটায় সব রাউটারে ঢুকতে ওয়্যারগার্ড ট্যাবে আসুন। প্রথমে রিয়েল আইপি থাকা মূল রাউটারটিকে হাব হিসেবে সেটআপ করুন। এরপর সাব-রাউটার এবং পেয়ার নিউ ফোন বাটনে চাপুন। সবশেষে ওপরের ভিপিএন সুইচ অন করলেই রিমোট কন্ট্রোল চালু হবে।",
        "steps": [
            ("১", "১ নম্বর কার্ডে Real IP-যুক্ত রাউটার সিলেক্ট করে Setup Hub করুন"),
            ("২", "২ নম্বরে সাব-রাউটার ও ৩ নম্বরে 'Pair New Phone' চাপুন"),
            ("৩", "অন্য অ্যাডমিন ফোনে চাইলে সরাসরি '.conf ইমপোর্ট' ব্যবহার করুন"),
            ("৪", "এবার ওপরের 'VPN' সুইচ ON করলেই মোবাইল ডাটা থেকে সব চলবে!"),
        ],
        "active_tab": 2,
        "vpn_on": True,
        "phone_html": """
          <div class="p-card" style="background:#ecfdf5;border-color:#86efac">
            <div class="p-row">
              <div><b>Remote VPN (WireGuard)</b><div class="p-muted">Connected • 10.8.0.2/32</div></div>
              <span class="badge-on">ON</span>
            </div>
          </div>
          <div class="p-card">
            <div class="p-title">১. মেইন হাব রাউটার (Real IP)</div>
            <div class="p-field"><label>Hub Public Real IP</label><div>103.10.20.30</div></div>
            <div class="p-btn-sm tap-ring" style="display:block;text-align:center" data-tap="1">Setup Hub Router (10.8.0.1)</div>
          </div>
          <div class="p-card">
            <div class="p-title">৩. অ্যাডমিন ফোন অটো-পেয়ারিং</div>
            <div class="p-btn-sm tap-ring-blue" style="display:block;text-align:center" data-tap="2">Pair New Phone / Share .conf</div>
          </div>
        """,
    },
]


HTML_TEMPLATE = """<!DOCTYPE html>
<html lang="bn">
<head>
<meta charset="UTF-8" />
<style>
  * { box-sizing: border-box; margin: 0; padding: 0; }
  body {
    width: 1280px;
    height: 720px;
    overflow: hidden;
    font-family: "Noto Sans Bengali", "Noto Sans", system-ui, sans-serif;
    background: linear-gradient(135deg, #0b1324 0%, #0f172a 60%, #172554 100%);
    color: #f8fafc;
    display: flex;
    padding: 28px 42px;
    gap: 38px;
    align-items: center;
  }

  /* Left Phone Frame */
  .phone {
    width: 344px;
    height: 660px;
    background: #f1f5f9;
    border-radius: 36px;
    border: 8px solid #334155;
    box-shadow: 0 24px 60px rgba(0, 0, 0, 0.55);
    display: flex;
    flex-direction: column;
    overflow: hidden;
    flex-shrink: 0;
    color: #0f172a;
    position: relative;
  }
  .phone-top {
    background: #0f172a;
    color: #fff;
    padding: 14px 14px 12px;
    display: flex;
    justify-content: space-between;
    align-items: center;
  }
  .phone-top h4 { font-size: 14px; font-weight: 800; }
  .phone-top small { font-size: 10px; color: #94a3b8; display: block; }
  .vpn-pill {
    display: flex;
    align-items: center;
    gap: 6px;
    font-size: 10px;
    font-weight: 800;
  }
  .sw {
    width: 34px; height: 18px; border-radius: 99px;
    background: __SW_BG__;
    padding: 2px;
    display: flex;
    justify-content: __SW_JUSTIFY__;
  }
  .sw-knob { width: 14px; height: 14px; border-radius: 50%; background: #fff; }
  .sw-tap { outline: 3px solid #f43f5e; outline-offset: 2px; border-radius: 99px; }

  .phone-body {
    flex: 1;
    padding: 10px;
    display: flex;
    flex-direction: column;
    gap: 8px;
    overflow: hidden;
  }
  .phone-nav {
    background: #ffffff;
    border-top: 1px solid #cbd5e1;
    display: grid;
    grid-template-columns: repeat(4, 1fr);
    padding: 8px 4px;
    font-size: 10px;
    text-align: center;
    font-weight: 700;
    color: #64748b;
  }
  .phone-nav .nav-act {
    color: #0f766e;
    background: #ccfbf1;
    border-radius: 10px;
    padding: 4px 2px;
  }

  .p-card {
    background: #fff;
    border: 1px solid #e2e8f0;
    border-radius: 14px;
    padding: 10px;
    display: flex;
    flex-direction: column;
    gap: 6px;
  }
  .p-card-selected { border: 2px solid #0f766e; }
  .p-title { font-size: 13px; font-weight: 800; color: #0f172a; }
  .p-muted { font-size: 11px; color: #64748b; }
  .p-stat { font-size: 11px; font-weight: 700; color: #0f172a; }
  .p-btn {
    background: #0f766e; color: #fff; text-align: center;
    padding: 9px 8px; border-radius: 10px; font-size: 11.5px; font-weight: 800;
    position: relative;
  }
  .p-btn-sm {
    background: #0f766e; color: #fff; padding: 6px 12px;
    border-radius: 8px; font-size: 11px; font-weight: 800;
    position: relative;
  }
  .p-btn-out {
    background: #fff; color: #0f766e; border: 1px solid #0f766e;
    text-align: center; padding: 8px; border-radius: 10px; font-size: 11px; font-weight: 700;
  }
  .p-btn-tonal {
    background: #e0f2fe; color: #0369a1; text-align: center;
    padding: 9px 8px; border-radius: 10px; font-size: 11.5px; font-weight: 800;
    position: relative;
  }
  .p-field {
    border: 1px solid #cbd5e1; border-radius: 8px; padding: 5px 8px; background: #f8fafc;
  }
  .p-field label { display: block; font-size: 9.5px; color: #64748b; }
  .p-field div { font-size: 11.5px; font-weight: 700; color: #0f172a; }
  .p-tabs {
    display: flex; gap: 6px; font-size: 10.5px; font-weight: 700;
    border-bottom: 1px solid #cbd5e1; padding-bottom: 5px;
  }
  .p-tab { color: #64748b; padding: 3px 6px; }
  .p-tab-act { color: #0f766e; border-bottom: 2px solid #0f766e; padding: 3px 6px; }
  .p-toolbar { display: flex; gap: 5px; align-items: center; }
  .p-chip { background: #0f766e; color: #fff; padding: 6px 10px; border-radius: 99px; font-size: 10.5px; font-weight: 700; }
  .p-chip-out { background: #fff; border: 1px solid #cbd5e1; padding: 6px 10px; border-radius: 99px; font-size: 10.5px; font-weight: 700; }
  .p-icon { background: #fff; border: 1px solid #cbd5e1; width: 28px; height: 28px; border-radius: 8px; display: inline-flex; align-items: center; justify-content: center; font-size: 13px; }
  .p-row { display: flex; justify-content: space-between; align-items: center; }
  .p-row-end { display: flex; justify-content: flex-end; align-items: center; gap: 12px; margin-top: 4px; }
  .txt-red { color: #dc2626; font-size: 11px; font-weight: 700; }
  .badge-on { background: #dcfce7; color: #15803d; padding: 3px 8px; border-radius: 99px; font-size: 10px; font-weight: 800; }
  .ws-head { background: #1e293b; color: #fff; padding: 7px 10px; border-radius: 10px; font-size: 12px; font-weight: 800; }
  .portal-head { background: linear-gradient(135deg, #0f766e, #0369a1); padding: 12px; border-radius: 12px; }
  .portal-grid { display: grid; grid-template-columns: 1fr 1fr; gap: 6px; }
  .pkg { background: #fff; border: 1.5px solid #cbd5e1; border-radius: 10px; padding: 8px; font-size: 11px; display: flex; flex-direction: column; }
  .pkg.sel { border-color: #0f766e; background: #f0fdfa; }
  .copy-pill { background: #e2e8f0; padding: 2px 8px; border-radius: 6px; font-size: 10px; font-weight: 700; }
  .warn-float {
    background: #fef2f2; border: 1.5px solid #ef4444; color: #b91c1c;
    border-radius: 10px; padding: 8px; font-size: 11px; font-weight: 800; text-align: center;
  }

  /* Tap Pointer Ring */
  .tap-ring {
    box-shadow: 0 0 0 4px #f43f5e, 0 0 18px rgba(244, 63, 94, 0.8);
  }
  .tap-ring::after {
    content: "👆 " attr(data-tap);
    position: absolute;
    right: -6px;
    top: -12px;
    background: #e11d48;
    color: #fff;
    font-size: 10px;
    font-weight: 900;
    padding: 2px 7px;
    border-radius: 99px;
    border: 2px solid #fff;
  }
  .tap-ring-blue {
    box-shadow: 0 0 0 3px #0284c7;
  }
  .tap-ring-blue::after {
    content: "👆 " attr(data-tap);
    position: absolute;
    right: -6px;
    top: -12px;
    background: #0284c7;
    color: #fff;
    font-size: 10px;
    font-weight: 900;
    padding: 2px 7px;
    border-radius: 99px;
    border: 2px solid #fff;
  }

  /* Right Explanation Panel */
  .right {
    flex: 1;
    display: flex;
    flex-direction: column;
    gap: 18px;
  }
  .top-pill-row { display: flex; justify-content: space-between; align-items: center; }
  .brand-tag { color: #38bdf8; font-size: 20px; font-weight: 800; }
  .part-badge {
    background: #0f766e; color: #fff; padding: 8px 18px;
    border-radius: 999px; font-size: 16px; font-weight: 800;
  }
  h1 { font-size: 38px; line-height: 1.25; font-weight: 800; color: #fff; }
  .steps-list { display: flex; flex-direction: column; gap: 12px; }
  .step-item {
    display: flex; align-items: center; gap: 16px;
    background: rgba(255, 255, 255, 0.08);
    border: 1px solid rgba(255, 255, 255, 0.14);
    border-radius: 14px;
    padding: 14px 18px;
    font-size: 21px;
    font-weight: 600;
    line-height: 1.38;
  }
  .step-num {
    width: 38px; height: 38px; border-radius: 50%;
    background: #14b8a6; color: #0f172a;
    display: flex; align-items: center; justify-content: center;
    font-size: 20px; font-weight: 900; flex-shrink: 0;
  }
  .tip-box {
    background: rgba(245, 158, 11, 0.15);
    border: 1.5px solid #f59e0b;
    color: #fde68a;
    border-radius: 14px;
    padding: 14px 18px;
    font-size: 19px;
    font-weight: 700;
  }
  .progress-bar {
    height: 8px; background: rgba(255, 255, 255, 0.14);
    border-radius: 99px; overflow: hidden; margin-top: 4px;
  }
  .progress-fill { height: 100%; width: __PCT__%; background: linear-gradient(90deg, #14b8a6, #38bdf8); }
</style>
</head>
<body>
  <div class="phone">
    <div class="phone-top">
      <div>
        <h4>FR Router Setup - Admin</h4>
        <small>এফ আর রাউটার সেটআপ • আনলিমিটেড</small>
      </div>
      <div class="vpn-pill __VPN_RING__">
        <span>__VPN_TXT__</span>
        <div class="sw"><div class="sw-knob"></div></div>
      </div>
    </div>
    <div class="phone-body">
      __PHONE_HTML__
    </div>
    <div class="phone-nav">
      <div class="__NAV0__">ড্যাশবোর্ড</div>
      <div class="__NAV1__">কন্ট্রোল</div>
      <div class="__NAV2__">WireGuard</div>
      <div class="__NAV3__">অটো-সেটআপ</div>
    </div>
  </div>

  <div class="right">
    <div class="top-pill-row">
      <span class="brand-tag">প্র্যাকটিক্যাল ব্যবহারের ভিডিও গাইড</span>
      <span class="part-badge">__BADGE__</span>
    </div>
    <h1>__TITLE__</h1>
    <div class="steps-list">
      __STEPS_HTML__
    </div>
    <div class="tip-box">💡 __TIP__</div>
    <div class="progress-bar"><div class="progress-fill"></div></div>
  </div>
</body>
</html>
"""


def render_html(scene, idx, total):
    pct = int(((idx + 1) / total) * 100)
    steps_html = "\n".join(
        f'<div class="step-item"><span class="step-num">{n}</span><span>{txt}</span></div>'
        for n, txt in scene["steps"]
    )
    vpn_on = scene.get("vpn_on", False)
    sw_bg = "#10b981" if vpn_on else "#64748b"
    sw_justify = "flex-end" if vpn_on else "flex-start"
    vpn_txt = "VPN ON" if vpn_on else "VPN"
    vpn_ring = "sw-tap" if scene["id"] == "08_wireguard_vpn" else ""

    act = scene.get("active_tab", 0)
    html = (
        HTML_TEMPLATE.replace("__SW_BG__", sw_bg)
        .replace("__SW_JUSTIFY__", sw_justify)
        .replace("__VPN_TXT__", vpn_txt)
        .replace("__VPN_RING__", vpn_ring)
        .replace("__PHONE_HTML__", scene["phone_html"])
        .replace("__BADGE__", scene["badge"])
        .replace("__TITLE__", scene["title"])
        .replace("__STEPS_HTML__", steps_html)
        .replace("__TIP__", scene["tip"])
        .replace("__PCT__", str(pct))
    )
    for i in range(4):
        html = html.replace(f"__NAV{i}__", "nav-act" if i == act else "")
    return html


async def synthesize_tts(text, out_mp3):
    try:
        import edge_tts
        communicate = edge_tts.Communicate(text, voice="bn-BD-NabanitaNeural", rate="+3%")
        await communicate.save(out_mp3)
        if os.path.exists(out_mp3) and os.path.getsize(out_mp3) > 1000:
            return "edge-tts"
    except Exception as e:
        print(f"[WARN] edge-tts failed ({e}), falling back to gTTS...", file=sys.stderr)

    from gtts import gTTS
    tts = gTTS(text=text, lang="bn", slow=False)
    tts.save(out_mp3)
    return "gTTS"


def get_duration(media_path):
    r = subprocess.run(
        [
            "ffprobe", "-v", "error", "-show_entries", "format=duration",
            "-of", "default=noprint_wrappers=1:nokey=1", media_path,
        ],
        stdout=subprocess.PIPE,
        stderr=subprocess.PIPE,
        check=True,
    )
    return float(r.stdout.decode().strip())


async def screenshot_html(page, html_path, png_path):
    await page.goto("file://" + html_path)
    await page.wait_for_timeout(150)
    await page.screenshot(path=png_path)


async def main():
    from playwright.async_api import async_playwright
    tmpdir = tempfile.mkdtemp(prefix="fr_video_")
    try:
        clips = []
        total = len(SCENES)
        async with async_playwright() as p:
            browser = await p.chromium.launch()
            page = await browser.new_page(viewport={"width": 1280, "height": 720})
            for idx, scene in enumerate(SCENES):
                sid = scene["id"]
                html_path = os.path.join(tmpdir, f"{sid}.html")
                png_path = os.path.join(tmpdir, f"{sid}.png")
                mp3_path = os.path.join(tmpdir, f"{sid}.mp3")
                clip_path = os.path.join(tmpdir, f"{sid}.mp4")

                with open(html_path, "w", encoding="utf-8") as f:
                    f.write(render_html(scene, idx, total))

                await screenshot_html(page, html_path, png_path)
                engine = await synthesize_tts(scene["narration"], mp3_path)
                dur = get_duration(mp3_path)
                total_dur = dur + 0.7

                print(f"[{sid}] engine={engine}, audio={dur:.2f}s, clip={total_dur:.2f}s")

                subprocess.run(
                    [
                        "ffmpeg", "-y",
                        "-loop", "1", "-t", f"{total_dur:.2f}", "-i", png_path,
                        "-i", mp3_path,
                        "-vf", f"scale=1280:720,fade=t=in:st=0:d=0.35,fade=t=out:st={total_dur-0.35:.2f}:d=0.35,format=yuv420p",
                        "-af", "apad",
                        "-c:v", "libx264", "-preset", "medium", "-crf", "20", "-r", "30",
                        "-c:a", "aac", "-b:a", "128k", "-ar", "44100",
                        "-t", f"{total_dur:.2f}",
                        clip_path,
                    ],
                    check=True,
                    stdout=subprocess.PIPE,
                    stderr=subprocess.PIPE,
                )
                clips.append(clip_path)
            await browser.close()

        concat_txt = os.path.join(tmpdir, "concat.txt")
        with open(concat_txt, "w") as f:
            for c in clips:
                f.write(f"file '{c}'\n")

        subprocess.run(
            [
                "ffmpeg", "-y", "-f", "concat", "-safe", "0", "-i", concat_txt,
                "-c:v", "libx264", "-preset", "medium", "-crf", "20",
                "-c:a", "aac", "-b:a", "128k", "-movflags", "+faststart",
                OUT_MP4,
            ],
            check=True,
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
        )
        final_dur = get_duration(OUT_MP4)
        size_mb = os.path.getsize(OUT_MP4) / (1024 * 1024)
        print(f"SUCCESS: Generated {OUT_MP4} ({final_dur:.1f}s, {size_mb:.2f} MB)")
    finally:
        shutil.rmtree(tmpdir, ignore_errors=True)


if __name__ == "__main__":
    asyncio.run(main())

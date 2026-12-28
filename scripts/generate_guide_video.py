#!/usr/bin/env python3
"""
Generate a 1280x720 HD Bengali Guide Video (FR-Router-Setup-Bangla-Guide.mp4)
Uses Chromium headless (or Playwright) for crisp Noto Sans Bengali rendering
and edge-tts (bn-BD-NabanitaNeural) with gTTS fallback + ffmpeg.
"""
import asyncio
import json
import os
import shutil
import subprocess
import sys
import tempfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT_MP4 = sys.argv[1] if len(sys.argv) > 1 else os.path.join(ROOT, "FR-Router-Setup-Bangla-Guide.mp4")

SCENES = [
    {
        "id": "01_intro",
        "step": "পরিচিতি • FR Router Setup",
        "title": "এফ আর রাউটার সেটআপ — সম্পূর্ণ বাংলা গাইড",
        "subtitle": "শূন্য মাসিক সার্ভার খরচ • আনলিমিটেড রাউটার ও অ্যাডমিন • OpenWrt অন-রাউটার বিলিং",
        "narration": "স্বাগতম এফ আর রাউটার সেটআপ সিস্টেমে। কোনো মাসিক সার্ভার খরচ ছাড়াই, সরাসরি OpenWrt রাউটারের ভেতর থেকে আনলিমিটেড ওয়াইফাই হটস্পট ব্যবসা চালানোর সম্পূর্ণ বাংলা গাইড।",
        "cards": [
            ("শূন্য ক্লাউড খরচ", "সব ডাটাবেস, API ও পেমেন্ট পেজ সরাসরি রাউটারেই চলে"),
            ("আনলিমিটেড অ্যাক্সেস", "যত খুশি অ্যাডমিন ফোন, রাউটার, কাস্টমার ও ভাউচার"),
            ("অটোমেশন ইঞ্জিন", "কোনো কোডিং ছাড়াই ১-ক্লিকে SSH সেটআপ ও স্পিড কন্ট্রোল"),
            ("বিল্ট-ইন WireGuard", "মোবাইল ডাটা থেকে দূরবর্তী সব রাউটার সরাসরি কন্ট্রোল"),
        ],
        "accent": "#0f766e",
        "badge": "START GUIDE",
    },
    {
        "id": "02_ssh_network",
        "step": "ধাপ ১ • অটো-সেটআপ ও নেটওয়ার্ক",
        "title": "১-ক্লিকে SSH অটো-সেটআপ ও PPPoE / WiFi",
        "subtitle": "নতুন OpenWrt রাউটারে কোনো কোডিং ছাড়াই পুরো সিস্টেম ইন্সটল",
        "narration": "ধাপ এক: নতুন OpenWrt রাউটারের ওয়াইফাইয়ে যুক্ত হয়ে অ্যাডমিন অ্যাপের অটো-সেটআপ ট্যাবে রাউটারের আইপি ও রুট পাসওয়ার্ড দিন। এক ক্লিকেই পোর্টাল, ডাটাবেস ও ওপেন ওয়াইফাই সেটআপ হয়ে যাবে। এরপর নেটওয়ার্ক ট্যাব থেকে PPPoE বা ডাইনামিক আইপি এবং ওয়াইফাই নাম পরিবর্তন করতে পারবেন।",
        "cards": [
            ("১. অটো-সেটআপ ট্যাব", "রাউটারের নাম, IP (192.168.1.1) ও Root পাসওয়ার্ড লিখুন"),
            ("২. অটো SSH প্রোভিশনিং", "openNDS, SQLite, tc, WireGuard ও পোর্টাল অটো ইন্সটল হয়"),
            ("৩. নেটওয়ার্ক ও PPPoE", "PPPoE ইউজার/পাসওয়ার্ড বা DHCP ও WiFi SSID সেট করুন"),
            ("৪. ১৫ সেকেন্ড রোলব্যাক", "ভুল সেটিংসে সংযোগ না কাটতে অটো-রোলব্যাক ও LuCI শর্টকাট"),
        ],
        "accent": "#0369a1",
        "badge": "STEP 1 / 4",
    },
    {
        "id": "03_payment_flow",
        "step": "ধাপ ২ • ক্যাপটিভ পোর্টাল ও পেমেন্ট",
        "title": "ওপেন ওয়াইফাই, bKash/Nagad ও OK Approve",
        "subtitle": "পাসওয়ার্ড ছাড়াই কানেক্ট -> পেমেন্ট সাবমিট -> ১-ক্লিকে ইন্টারনেট চালু",
        "narration": "ধাপ দুই: কাস্টমার পাসওয়ার্ড ছাড়া ওয়াইফাইয়ে কানেক্ট করলেই অটোমেটিক পেমেন্ট পেজ ওপেন হবে। কাস্টমার প্যাকেজ বেছে নিয়ে বিকাশ বা নগদে টাকা পাঠিয়ে TrxID সাবমিট করবে। আপনার অ্যাডমিন অ্যাপে নোটিফিকেশন এলে OK বাটনে চাপার সাথে সাথেই নির্ধারিত স্পিডে ইন্টারনেট চালু হয়ে যাবে।",
        "cards": [
            ("ওপেন ওয়াইফাই কানেক্ট", "পাসওয়ার্ড ছাড়া ওয়াইফাইয়ে চাপলেই অটো পেমেন্ট পেজ খুলবে"),
            ("bKash / Nagad ও TrxID", "নম্বর কপি করে টাকা পাঠান ও TrxID জমা দিন (ডুপ্লিকেট ব্লক)"),
            ("অ্যাডমিন OK (Approve)", "অ্যাডমিন OK চাপলেই openNDS ও tc দিয়ে স্পিড চালু হবে"),
            ("Session PIN রিকানেক্ট", "MAC বদলালে ফোন নম্বর ও PIN দিয়ে আবার কানেক্ট করা যাবে"),
        ],
        "accent": "#be185d",
        "badge": "STEP 2 / 4",
    },
    {
        "id": "04_vouchers_admins",
        "step": "ধাপ ৩ • ভাউচার, স্পিড ও আনলিমিটেড অ্যাডমিন",
        "title": "ভাউচার কোড, ইউজার কন্ট্রোল ও QR শেয়ারিং",
        "subtitle": "যত খুশি অ্যাডমিন ফোন যুক্ত করুন কোনো থার্ড-পার্টি লিমিট ছাড়াই",
        "narration": "ধাপ তিন: দোকানে বিক্রির জন্য একসাথে দশ, পঞ্চাশ বা একশটি ভাউচার কোড তৈরি করুন। ইউজার ট্যাব থেকে যেকোনো কাস্টমারের স্পিড, মেয়াদ বা ব্লক নিয়ন্ত্রণ করা যায়। এছাড়া Share QR স্ক্যান করে কোনো লিমিট ছাড়াই একাধিক ফোনে অ্যাডমিন অ্যাক্সেস শেয়ার করতে পারবেন।",
        "cards": [
            ("বাল্ক ভাউচার তৈরি", "১০, ৫০ বা ১০০টি ইউনিক কোড (FR-XXXXXX) বানিয়ে শেয়ার করুন"),
            ("লাইভ ইউজার কন্ট্রোল", "চলতি ইউজারের স্পিড (Mbps), সময় বৃদ্ধি বা ১-ক্লিকে Block"),
            ("আনলিমিটেড অ্যাডমিন QR", "Share QR স্ক্যান করে ৫০+ ফোনে একই রাউটার কন্ট্রোল করুন"),
            ("১-ক্লিক কনফিগ ক্লোন", "পুরনো রাউটারের প্যাকেজ ও সেটিংস নতুন রাউটারে কপি করুন"),
        ],
        "accent": "#7c3aed",
        "badge": "STEP 3 / 4",
    },
    {
        "id": "05_wireguard_vpn",
        "step": "ধাপ ৪ • বিল্ট-ইন WireGuard রিমোট VPN",
        "title": "দূর থেকে মোবাইল ডাটায় সব রাউটার নিয়ন্ত্রণ",
        "subtitle": "নিজস্ব Hub রাউটার (10.8.0.1) + অ্যাপের ভেতরেই ১-ক্লিক VPN টগল",
        "narration": "ধাপ চার: দূর থেকে মোবাইল ডাটায় সব রাউটার নিয়ন্ত্রণ করতে একটি Real IP রাউটারকে হাব হিসেবে সেটআপ করুন। এরপর সাব-রাউটার ও অ্যাডমিন ফোন অটো-পেয়ার করুন। ড্যাশবোর্ডের VPN সুইচ অন করলেই যেকোনো জায়গা থেকে সব রাউটার পরিচালনা করতে পারবেন।",
        "cards": [
            ("১. Hub রাউটার সেটআপ", "Real IP-যুক্ত মূল রাউটারে wg0 (10.8.0.1) ও UDP 51820 চালু করুন"),
            ("২. সাব-রাউটার অটো-পেয়ার", "বাকি রাউটারগুলো অটো 10.8.0.2, 10.8.0.3 আইপি পাবে"),
            ("৩. ১-ক্লিক VPN সুইচ", "অ্যাডমিন অ্যাপের টপ বার থেকে VPN ON করলেই রিমোট অ্যাক্সেস"),
            ("৪. Peer মনিটর ও Revoke", "Handshake/ডাটা দেখুন এবং ১ ক্লিকে যেকোনো Peer বাতিল করুন"),
        ],
        "accent": "#0f172a",
        "badge": "STEP 4 / 4",
    },
    {
        "id": "06_outro",
        "step": "প্রস্তুত • শুরু করুন",
        "title": "আজই আপনার হটস্পট নেটওয়ার্ক চালু করুন",
        "subtitle": "অ্যাডমিন অ্যাপ + ইউজার অ্যাপ + ১৬MB+ Flash OpenWrt রাউটার",
        "narration": "এখনই অ্যাডমিন অ্যাপ ও ইউজার অ্যাপ ডাউনলোড করে আপনার নিজের আনলিমিটেড ওয়াইফাই হটস্পট নেটওয়ার্ক চালু করুন। ধন্যবাদ!",
        "cards": [
            ("FR Router Setup - Admin", "রাউটার সেটআপ, পেমেন্ট অ্যাপ্রুভ ও WireGuard VPN কন্ট্রোল"),
            ("FR Router Setup (User)", "কাস্টমারের লাইভ সময়, ডাটা ব্যালেন্স ও রিনিউ অ্যাপ"),
            ("নিরাপদ রাউটার চেক", "ইন্সটলের আগে Compatibility Checker দিয়ে ১৬MB+ Flash যাচাই করুন"),
            ("GitHub থেকে ডাউনলোড", "github.com/rfajle880-commits/fr-router-setup"),
        ],
        "accent": "#0f766e",
        "badge": "FR ROUTER SETUP",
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
    background: linear-gradient(135deg, #0b1324 0%, #0f172a 55%, #111827 100%);
    color: #f8fafc;
    display: flex;
    flex-direction: column;
    justify-content: space-between;
    padding: 44px 56px;
    position: relative;
  }
  .glow {
    position: absolute;
    top: -140px;
    right: -120px;
    width: 520px;
    height: 520px;
    border-radius: 50%;
    background: radial-gradient(circle, __ACCENT__66 0%, transparent 70%);
    z-index: 0;
  }
  .top-bar {
    display: flex;
    justify-content: space-between;
    align-items: center;
    z-index: 1;
  }
  .brand-chip {
    display: flex;
    align-items: center;
    gap: 14px;
    font-size: 22px;
    font-weight: 800;
    color: #e2e8f0;
  }
  .logo-box {
    width: 44px;
    height: 44px;
    border-radius: 12px;
    background: __ACCENT__;
    display: flex;
    align-items: center;
    justify-content: center;
    box-shadow: 0 8px 20px __ACCENT__66;
  }
  .step-badge {
    background: __ACCENT__;
    color: #ffffff;
    font-size: 18px;
    font-weight: 800;
    padding: 10px 22px;
    border-radius: 999px;
    letter-spacing: 0.04em;
  }
  .hero {
    z-index: 1;
    margin-top: 10px;
  }
  .step-label {
    color: #38bdf8;
    font-size: 21px;
    font-weight: 700;
    margin-bottom: 10px;
  }
  h1 {
    font-size: 46px;
    font-weight: 800;
    line-height: 1.24;
    color: #ffffff;
    margin-bottom: 12px;
  }
  .subtitle {
    font-size: 22px;
    color: #cbd5e1;
    font-weight: 500;
  }
  .grid {
    display: grid;
    grid-template-columns: 1fr 1fr;
    gap: 20px;
    z-index: 1;
    margin: 18px 0;
  }
  .card {
    background: rgba(255, 255, 255, 0.07);
    border: 1.5px solid rgba(255, 255, 255, 0.14);
    border-left: 6px solid __ACCENT__;
    border-radius: 18px;
    padding: 22px 24px;
  }
  .card h2 {
    font-size: 24px;
    font-weight: 800;
    color: #ffffff;
    margin-bottom: 8px;
  }
  .card p {
    font-size: 19px;
    line-height: 1.45;
    color: #cbd5e1;
  }
  .footer {
    z-index: 1;
    display: flex;
    justify-content: space-between;
    align-items: center;
    border-top: 1px solid rgba(255, 255, 255, 0.14);
    padding-top: 14px;
    font-size: 17px;
    color: #94a3b8;
  }
  .progress-wrap {
    width: 340px;
    height: 10px;
    background: rgba(255, 255, 255, 0.12);
    border-radius: 999px;
    overflow: hidden;
  }
  .progress-fill {
    width: __PCT__%;
    height: 100%;
    background: linear-gradient(90deg, #14b8a6, #38bdf8);
  }
</style>
</head>
<body>
  <div class="glow"></div>
  <div class="top-bar">
    <div class="brand-chip">
      <div class="logo-box">
        <svg viewBox="0 0 40 40" width="28" height="28">
          <path d="M9 17a15 15 0 0 1 22 0" stroke="#fff" stroke-width="3" fill="none" stroke-linecap="round"/>
          <path d="M13.5 22a9 9 0 0 1 13 0" stroke="#fff" stroke-width="3" fill="none" stroke-linecap="round"/>
          <circle cx="20" cy="28" r="3" fill="#fff"/>
        </svg>
      </div>
      <span>FR Router Setup (এফ আর রাউটার সেটআপ)</span>
    </div>
    <div class="step-badge">__BADGE__</div>
  </div>

  <div class="hero">
    <div class="step-label">__STEP__</div>
    <h1>__TITLE__</h1>
    <div class="subtitle">__SUBTITLE__</div>
  </div>

  <div class="grid">
    __CARDS__
  </div>

  <div class="footer">
    <span>Zero Paid Server • Unlimited Multi-Router & Admin System</span>
    <div class="progress-wrap"><div class="progress-fill"></div></div>
  </div>
</body>
</html>
"""


def render_html(scene, idx, total):
    pct = int(((idx + 1) / total) * 100)
    cards_html = "\n".join(
        f'<div class="card"><h2>{t}</h2><p>{d}</p></div>' for t, d in scene["cards"]
    )
    html = (
        HTML_TEMPLATE.replace("__ACCENT__", scene["accent"])
        .replace("__BADGE__", scene["badge"])
        .replace("__STEP__", scene["step"])
        .replace("__TITLE__", scene["title"])
        .replace("__SUBTITLE__", scene["subtitle"])
        .replace("__CARDS__", cards_html)
        .replace("__PCT__", str(pct))
    )
    return html


async def synthesize_tts(text, out_mp3):
    # Try natural Bangladeshi neural voice via edge-tts first
    try:
        import edge_tts
        communicate = edge_tts.Communicate(text, voice="bn-BD-NabanitaNeural", rate="+4%")
        await communicate.save(out_mp3)
        if os.path.exists(out_mp3) and os.path.getsize(out_mp3) > 1000:
            return "edge-tts"
    except Exception as e:
        print(f"[WARN] edge-tts failed ({e}), falling back to gTTS...", file=sys.stderr)

    # Fallback to gTTS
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

                # Render individual clip with fade-in/fade-out and silence padding at tail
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

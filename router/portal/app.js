(function () {
  const API = "/api/v1";
  const qs = new URLSearchParams(window.location.search);
  const state = {
    mac: qs.get("mac") || qs.get("clientmac") || localStorage.getItem("fr_mac") || "",
    token: localStorage.getItem("fr_session_token") || "",
    packages: [],
    selectedPkgId: null,
    pollTimer: null
  };

  const el = (id) => document.getElementById(id);

  function showAlert(msg, type) {
    const box = el("alertBox");
    box.textContent = msg;
    box.className = "alert " + (type || "error");
    box.classList.remove("hidden");
  }

  function hideAlert() {
    el("alertBox").classList.add("hidden");
  }

  function formatDuration(mins) {
    if (mins >= 1440) return Math.round(mins / 1440) + " দিন";
    if (mins >= 60) return Math.round(mins / 60) + " ঘণ্টা";
    return mins + " মিনিট";
  }

  function formatSeconds(sec) {
    const d = Math.floor(sec / 86400);
    const h = Math.floor((sec % 86400) / 3600);
    const m = Math.floor((sec % 3600) / 60);
    if (d > 0) return d + " দিন " + h + " ঘণ্টা";
    if (h > 0) return h + " ঘণ্টা " + m + " মিনিট";
    return m + " মিনিট";
  }

  // Tab switching
  document.querySelectorAll(".tab").forEach((btn) => {
    btn.addEventListener("click", () => {
      document.querySelectorAll(".tab").forEach((b) => b.classList.remove("active"));
      document.querySelectorAll(".tab-panel").forEach((p) => p.classList.remove("active"));
      btn.classList.add("active");
      el("tab-" + btn.dataset.tab).classList.add("active");
      hideAlert();
    });
  });

  // Copy buttons
  document.querySelectorAll(".copy-btn").forEach((btn) => {
    btn.addEventListener("click", () => {
      const target = el(btn.dataset.copy);
      if (!target) return;
      const text = target.textContent.trim();
      if (navigator.clipboard && navigator.clipboard.writeText) {
        navigator.clipboard.writeText(text);
      } else {
        const tmp = document.createElement("textarea");
        tmp.value = text;
        document.body.appendChild(tmp);
        tmp.select();
        document.execCommand("copy");
        document.body.removeChild(tmp);
      }
      const orig = btn.textContent;
      btn.textContent = "Copied!";
      setTimeout(() => (btn.textContent = orig), 1400);
    });
  });

  function renderPackages() {
    const grid = el("packagesGrid");
    if (!state.packages.length) {
      grid.innerHTML = '<div class="skeleton">কোনো সক্রিয় প্যাকেজ নেই</div>';
      return;
    }
    grid.innerHTML = "";
    state.packages.forEach((p, idx) => {
      if (state.selectedPkgId === null && idx === 0) state.selectedPkgId = p.id;
      const card = document.createElement("button");
      card.type = "button";
      card.className = "pkg-card" + (state.selectedPkgId === p.id ? " selected" : "");
      const speedMbps = (p.speed_down_kbps / 1024).toFixed(1).replace(/\.0$/, "");
      const dataText = p.data_limit_mb > 0 ? (p.data_limit_mb / 1024).toFixed(1).replace(/\.0$/, "") + " GB" : "আনলিমিটেড";
      card.innerHTML =
        '<div class="pkg-name">' + escapeHtml(p.name) + "</div>" +
        '<div class="pkg-price">৳' + p.price_bdt + "</div>" +
        '<div class="pkg-meta">' + formatDuration(p.duration_minutes) + " • " + speedMbps + " Mbps • " + dataText + "</div>";
      card.addEventListener("click", () => {
        state.selectedPkgId = p.id;
        renderPackages();
      });
      grid.appendChild(card);
    });

    const chosen = state.packages.find((x) => x.id === state.selectedPkgId);
    if (chosen) {
      el("selectedSummary").textContent = "নির্বাচিত: " + chosen.name + " — মূল্য ৳" + chosen.price_bdt;
    }
  }

  function escapeHtml(s) {
    return String(s || "").replace(/[&<>"']/g, (c) => ({
      "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;"
    })[c]);
  }

  function renderStatus(data) {
    const sec = el("statusSection");
    if (!data || data.state === "none") {
      sec.classList.add("hidden");
      return;
    }
    sec.classList.remove("hidden");

    if (data.state === "pending") {
      sec.className = "card status-card pending";
      sec.innerHTML =
        '<h3><span class="spinner"></span>আপনার পেমেন্ট অনুমোদনের অপেক্ষায় আছে</h3>' +
        '<p class="muted" style="margin:6px 0 0">TrxID: <strong>' + escapeHtml(data.request?.trx_id || "") + '</strong> • অ্যাডমিন App থেকে OK চাপলেই স্বয়ংক্রিয়ভাবে ইন্টারনেট চালু হবে (প্রতি ৫ সেকেন্ডে চেক হচ্ছে)...</p>';
      startPolling();
    } else if (data.state === "active" && data.user) {
      localStorage.setItem("fr_session_token", data.user.session_token || "");
      state.token = data.user.session_token || "";
      stopPolling();
      sec.className = "card status-card active";
      const dataLeft = data.remaining_mb < 0 ? "আনলিমিটেড" : data.remaining_mb + " MB বাকি";
      sec.innerHTML =
        '<h3>ইন্টারনেট চালু হয়েছে!</h3>' +
        '<p style="font-size:0.86rem;margin-top:4px">প্যাকেজ: <strong>' + escapeHtml(data.user.package_name || "") + "</strong></p>" +
        '<p style="font-size:0.84rem">বাকি সময়: <strong>' + formatSeconds(data.remaining_seconds || 0) + "</strong> • ডাটা: <strong>" + dataLeft + "</strong></p>" +
        '<div class="token-badge">Session PIN: ' + escapeHtml(data.user.session_token || "") + "</div>" +
        '<p class="muted" style="margin:6px 0 0">MAC বদলে গেলে এই PIN দিয়ে "পুনরায় সংযুক্ত হোন" ট্যাব থেকে সংযুক্ত হতে পারবেন।</p>';
    } else if (data.state === "rejected") {
      stopPolling();
      sec.className = "card status-card rejected";
      sec.innerHTML =
        "<h3>পেমেন্ট অনুমোদিত হয়নি</h3>" +
        '<p class="muted" style="margin:6px 0 0">সঠিক Transaction ID দিয়ে আবার চেষ্টা করুন অথবা অ্যাডমিনের সাথে যোগাযোগ করুন।</p>';
    } else {
      sec.classList.add("hidden");
    }
  }

  async function apiFetch(path, opts) {
    const res = await fetch(API + path, opts);
    const data = await res.json().catch(() => ({}));
    if (!res.ok) {
      throw new Error(data.error || "সার্ভার ত্রুটি (" + res.status + ")");
    }
    return data;
  }

  async function checkStatus() {
    try {
      const q = new URLSearchParams();
      if (state.mac) q.set("mac", state.mac);
      if (state.token) q.set("token", state.token);
      const data = await apiFetch("/portal/status?" + q.toString());
      renderStatus(data);
    } catch (_) {}
  }

  function startPolling() {
    if (state.pollTimer) return;
    state.pollTimer = setInterval(checkStatus, 5000);
  }

  function stopPolling() {
    if (state.pollTimer) {
      clearInterval(state.pollTimer);
      state.pollTimer = null;
    }
  }

  async function loadPortalInfo() {
    try {
      const q = state.mac ? "?mac=" + encodeURIComponent(state.mac) : "";
      const info = await apiFetch("/portal/info" + q);
      el("brandTitle").textContent = info.brand_name || "FR Router Setup";
      el("routerName").textContent = info.router_name || "হটস্পট জোন";
      el("bkashNo").textContent = info.bkash_no || "-";
      el("nagadNo").textContent = info.nagad_no || "-";
      if (info.portal_notice) el("portalNotice").textContent = info.portal_notice;
      if (info.client_mac) {
        state.mac = info.client_mac;
        localStorage.setItem("fr_mac", info.client_mac);
      }
      el("devicePill").textContent = "ডিভাইস: " + (state.mac || info.client_ip || "সংযুক্ত");
      state.packages = info.packages || [];
      renderPackages();
    } catch (e) {
      showAlert("রাউটারের সাথে সংযোগ হচ্ছে না: " + e.message, "error");
    }
  }

  el("paymentForm").addEventListener("submit", async (e) => {
    e.preventDefault();
    hideAlert();
    if (!state.selectedPkgId) return showAlert("দয়া করে একটি প্যাকেজ নির্বাচন করুন", "error");
    const method = document.querySelector('input[name="method"]:checked').value;
    const phone = el("phoneInput").value.trim();
    const trxId = el("trxInput").value.trim();
    const btn = el("submitPayBtn");
    btn.disabled = true;
    try {
      const res = await apiFetch("/portal/payment-request", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          phone,
          mac_address: state.mac,
          package_id: state.selectedPkgId,
          method,
          trx_id: trxId
        })
      });
      if (res.mac_address) state.mac = res.mac_address;
      showAlert(res.message || "পেমেন্ট সাবমিট হয়েছে!", "success");
      checkStatus();
    } catch (err) {
      showAlert(err.message, "error");
    } finally {
      btn.disabled = false;
    }
  });

  el("voucherForm").addEventListener("submit", async (e) => {
    e.preventDefault();
    hideAlert();
    try {
      const res = await apiFetch("/portal/voucher-activate", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          code: el("voucherCode").value.trim(),
          phone: el("voucherPhone").value.trim(),
          mac_address: state.mac
        })
      });
      if (res.session_token) {
        state.token = res.session_token;
        localStorage.setItem("fr_session_token", res.session_token);
      }
      showAlert(res.message, "success");
      checkStatus();
    } catch (err) {
      showAlert(err.message, "error");
    }
  });

  el("reconnectForm").addEventListener("submit", async (e) => {
    e.preventDefault();
    hideAlert();
    try {
      const res = await apiFetch("/portal/reconnect", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          phone: el("recPhone").value.trim(),
          token: el("recToken").value.trim(),
          mac_address: state.mac
        })
      });
      if (res.session_token) {
        state.token = res.session_token;
        localStorage.setItem("fr_session_token", res.session_token);
      }
      showAlert(res.message, "success");
      checkStatus();
    } catch (err) {
      showAlert(err.message, "error");
    }
  });

  loadPortalInfo().then(checkStatus);
})();

(() => {
  "use strict";

  const APP_LABELS = {
    "com.google.android.apps.tv.dreamx": "Google TV Home",
    "com.google.android.tvlauncher": "Android TV Home",
    "com.google.android.youtube.tv": "YouTube",
    "com.google.android.youtube.tvmusic": "YouTube Music",
    "com.netflix.ninja": "Netflix",
    "com.amazon.amazonvideo.livingroom": "Prime Video",
    "com.disney.disneyplus": "Disney+",
    "com.spotify.tv.android": "Spotify",
    "com.plexapp.android": "Plex",
    "com.android.vending": "Play Store",
    "com.android.tv.settings": "TV Settings",
    "org.videolan.vlc": "VLC",
    "org.xbmc.kodi": "Kodi",
    "com.stremio.one": "Stremio",
  };

  const BG_PRESETS = {
    glacier: "radial-gradient(circle at 20% 20%, #7dd3fc 0%, transparent 50%), radial-gradient(circle at 80% 80%, #38bdf8 0%, transparent 52%), linear-gradient(155deg, #0c2340 0%, #1e3a8a 55%, #0f172a 100%)",
    aurora: "radial-gradient(circle at 15% 25%, #34d399 0%, transparent 48%), radial-gradient(circle at 85% 75%, #818cf8 0%, transparent 52%), linear-gradient(150deg, #06282a 0%, #1e1b4b 58%, #0f172a 100%)",
    sunset: "radial-gradient(circle at 20% 18%, #fb7185 0%, transparent 52%), radial-gradient(circle at 82% 78%, #f59e0b 0%, transparent 55%), linear-gradient(155deg, #4c0519 0%, #7c2d12 56%, #1e1b4b 100%)",
    midnight: "radial-gradient(circle at 25% 20%, #6366f1 0%, transparent 52%), radial-gradient(circle at 80% 85%, #a855f7 0%, transparent 52%), linear-gradient(155deg, #1e1b4b 0%, #0f172a 60%, #090d16 100%)",
    daylight: "radial-gradient(circle at 25% 18%, rgba(224, 242, 254, 0.9) 0%, transparent 52%), radial-gradient(circle at 80% 82%, rgba(165, 180, 252, 0.8) 0%, transparent 56%), linear-gradient(155deg, #475569 0%, #64748b 50%, #334155 100%)",
  };

  const isNativeApk = typeof window.AndroidBridge !== "undefined";

  const APP_SVGS = {
    youtube: '<svg viewBox="0 0 24 24"><rect x="1.5" y="4.5" width="21" height="15" rx="4.5" fill="#FF0000"/><path d="M10 9.2L15.6 12 10 14.8V9.2z" fill="#FFFFFF"/></svg>',
    netflix: '<svg viewBox="0 0 24 24"><path d="M6.5 3.5h3.3l4.4 12.1V3.5h3.3v17h-3.2L9.8 8.2v12.3H6.5v-17z" fill="#E50914"/></svg>',
    prime: '<svg viewBox="0 0 24 24"><path d="M4.2 14.2c4.4 3.4 10.6 3.5 15.2.3" stroke="#00A8E1" stroke-width="2.3" stroke-linecap="round" fill="none"/><path d="M16.5 13.6l3.3.5-.8 3.2" stroke="#00A8E1" stroke-width="2.1" stroke-linecap="round" stroke-linejoin="round" fill="none"/><text x="12" y="10.8" text-anchor="middle" font-size="6.4" font-weight="800" fill="#FFFFFF" font-family="system-ui,sans-serif">prime</text></svg>',
    disney: '<svg viewBox="0 0 24 24"><path d="M3.5 11.2c3-5 12-5.4 16-.8" stroke="#60A5FA" stroke-width="1.9" stroke-linecap="round" fill="none"/><path d="M18.6 8l.6 1.4 1.5.2-1.1 1 .3 1.5-1.3-.8-1.3.8.3-1.5-1.1-1 1.5-.2z" fill="#93C5FD"/><text x="11.2" y="18.2" text-anchor="middle" font-size="7.4" font-weight="800" fill="#FFFFFF" font-family="system-ui,sans-serif">D+</text></svg>',
    spotify: '<svg viewBox="0 0 24 24"><circle cx="12" cy="12" r="10" fill="#1DB954"/><path d="M7.2 9.4c3.4-1 7-.7 9.8.8M8 12.6c2.8-.8 5.8-.5 8.1.7M8.8 15.6c2.1-.6 4.4-.4 6.2.5" stroke="#0B1322" stroke-width="2" stroke-linecap="round" fill="none"/></svg>',
    plex: '<svg viewBox="0 0 24 24"><path d="M7.5 4.5h5l5.5 7.5-5.5 7.5h-5l5.5-7.5-5.5-7.5z" fill="#E5A00D"/></svg>',
    playstore: '<svg viewBox="0 0 24 24"><path d="M4.5 3.6c-.3.3-.5.8-.5 1.4v14c0 .6.2 1.1.5 1.4l8.3-8.4L4.5 3.6z" fill="#4285F4"/><path d="M15.6 14.8l-2.8-2.8-8.3 8.4c.4.3 1 .3 1.7-.1l9.4-5.5z" fill="#EA4335"/><path d="M15.6 9.2L6.2 3.7C5.5 3.3 4.9 3.3 4.5 3.6l8.3 8.4 2.8-2.8z" fill="#34A853"/><path d="M19.8 11c.8.5.8 1.5 0 2l-4.2 2.4-2.8-2.8 2.8-2.8L19.8 11z" fill="#FBBC05"/></svg>',
    settings: '<svg viewBox="0 0 24 24"><circle cx="12" cy="12" r="3.4" stroke="#FFFFFF" stroke-width="2" fill="none"/><path d="M19.4 15a1.65 1.65 0 0 0 .33 1.82l.06.06a2 2 0 1 1-2.83 2.83l-.06-.06a1.65 1.65 0 0 0-1.82-.33 1.65 1.65 0 0 0-1 1.51V21a2 2 0 0 1-4 0v-.09a1.65 1.65 0 0 0-1-1.51 1.65 1.65 0 0 0-1.82.33l-.06.06a2 2 0 1 1-2.83-2.83l.06-.06a1.65 1.65 0 0 0 .33-1.82 1.65 1.65 0 0 0-1.51-1H3a2 2 0 0 1 0-4h.09a1.65 1.65 0 0 0 1.51-1 1.65 1.65 0 0 0-.33-1.82l-.06-.06a2 2 0 1 1 2.83-2.83l.06.06a1.65 1.65 0 0 0 1.82.33H9a1.65 1.65 0 0 0 1-1.51V3a2 2 0 0 1 4 0v.09a1.65 1.65 0 0 0 1 1.51 1.65 1.65 0 0 0 1.82-.33l.06-.06a2 2 0 1 1 2.83 2.83l-.06.06a1.65 1.65 0 0 0-.33 1.82V9c.26.6.77 1 1.51 1H21a2 2 0 0 1 0 4h-.09c-.74 0-1.25.4-1.51 1z" stroke="#FFFFFF" stroke-width="1.8" fill="none"/></svg>',
  };

  const state = {
    ws: null,
    wsReady: false,
    tv: null,
    activeHost: null,
    devices: [],
    defaultApps: [],
    customApps: [],
    macros: [],
    background: null,
    transport: "wifi",
    bt: { supported: false, connected: false, deviceName: "", deviceAddress: "", devices: [] },
    ir: { hasEmitter: false, brand: localStorage.getItem("mt_ir_brand") || "samsung" },
    textMode: "ime",
    swipeStepPx: 38,
    pendingPairHost: "",
    mtStyle: ((s) => (s === "glassy" || s === "jelly" ? s : "frosted"))(localStorage.getItem("mt_glass_style")),
    mtBloom: localStorage.getItem("mt_nav_bloom") || "white",
  };

  // Tactile 96x96 ~4% glass grain texture
  function initGlassGrain() {
    try {
      const size = 96;
      const canvas = document.createElement("canvas");
      canvas.width = size;
      canvas.height = size;
      const ctx = canvas.getContext("2d");
      if (!ctx) return;
      const img = ctx.createImageData(size, size);
      let s = 7;
      for (let i = 0; i < img.data.length; i += 4) {
        s = (Math.imul(s, 1664525) + 1013904223) >>> 0;
        const v = (s >>> 24) & 255;
        img.data[i] = v;
        img.data[i + 1] = v;
        img.data[i + 2] = v;
        img.data[i + 3] = 10;
      }
      ctx.putImageData(img, 0, 0);
      document.documentElement.style.setProperty("--mt-grain", `url("${canvas.toDataURL("image/png")}")`);
    } catch (_) {}
  }

  // Closed-form damped harmonic spring
  class MtSpring {
    constructor(from, to, velocity, stiffness, dampingRatio, precision = 0.002) {
      this.from = from;
      this.to = to;
      this.x0 = from - to;
      this.v0 = velocity;
      this.omega = Math.sqrt(stiffness);
      this.zeta = dampingRatio;
      let settled = 0;
      if (Math.abs(to - from) > 1e-6) {
        for (let ms = 1; ms <= 2000; ms++) {
          if (Math.abs(this.offset(ms / 1000)) > precision) settled = ms;
        }
      }
      this.durationMs = settled;
    }

    offset(t) {
      if (this.zeta < 1.0) {
        const damped = this.omega * Math.sqrt(1.0 - this.zeta * this.zeta);
        return (
          Math.exp(-this.zeta * this.omega * t) *
          (this.x0 * Math.cos(damped * t) +
            ((this.v0 + this.zeta * this.omega * this.x0) / damped) * Math.sin(damped * t))
        );
      }
      return (this.x0 + (this.v0 + this.omega * this.x0) * t) * Math.exp(-this.omega * t);
    }

    getInterpolation(u) {
      if (u >= 1 || this.durationMs === 0) return 1;
      const val = this.to + this.offset((u * this.durationMs) / 1000);
      return (val - this.from) / (this.to - this.from);
    }

    sampleSpeed(u) {
      const du = 0.01;
      return Math.abs(this.getInterpolation(Math.min(1, u + du)) - this.getInterpolation(Math.max(0, u - du)));
    }
  }

  const clamp01 = (v) => Math.max(0, Math.min(1, v));
  const lerp = (a, b, t) => a + (b - a) * t;
  const springResponseToStiffness = (r) => {
    const w = (2 * Math.PI) / r;
    return w * w;
  };
  const easeEmphasizedDecel = (t) => {
    // M3 EMPHASIZED_DECELERATE approximation calibrated to fast initial launch
    if (t <= 0) return 0;
    if (t >= 1) return 1;
    return 1 - Math.pow(1 - t, 3.4);
  };
  const easeStandard = (t) => 1 - Math.pow(1 - t, 2.6);

  const $ = (sel) => document.querySelector(sel);
  const $$ = (sel) => Array.from(document.querySelectorAll(sel));

  let toastTimer = null;
  function showToast(msg, kind = "") {
    const el = $("#toast");
    el.textContent = msg;
    el.className = "toast" + (kind ? ` ${kind}` : "");
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => el.classList.add("hidden"), 3400);
  }

  function haptic(ms = 12) {
    if (isNativeApk && window.AndroidBridge.haptic) {
      try { window.AndroidBridge.haptic(ms); return; } catch (_) {}
    }
    if (navigator.vibrate) {
      try { navigator.vibrate(ms); } catch (_) {}
    }
  }

  function formatAppName(pkg) {
    if (!pkg) return "No App";
    if (APP_LABELS[pkg]) return APP_LABELS[pkg];
    const last = pkg.split(".").filter(Boolean).pop() || pkg;
    return last.charAt(0).toUpperCase() + last.slice(1);
  }

  function updateAmbientTheme(tv) {
    const root = document.documentElement;
    if (!tv || tv.status !== "connected") {
      root.style.setProperty("--glow-a", "rgba(100, 116, 139, 0.18)");
      root.style.setProperty("--glow-b", "rgba(71, 85, 105, 0.16)");
      root.style.setProperty("--glow-c", "rgba(148, 163, 184, 0.12)");
      return;
    }
    const pkg = (tv.current_app || "").toLowerCase();
    if (pkg.includes("youtube")) {
      root.style.setProperty("--glow-a", "rgba(239, 68, 68, 0.34)");
      root.style.setProperty("--glow-b", "rgba(245, 158, 11, 0.24)");
      root.style.setProperty("--glow-c", "rgba(220, 38, 38, 0.20)");
    } else if (pkg.includes("netflix")) {
      root.style.setProperty("--glow-a", "rgba(220, 38, 38, 0.36)");
      root.style.setProperty("--glow-b", "rgba(190, 18, 60, 0.24)");
      root.style.setProperty("--glow-c", "rgba(153, 27, 27, 0.22)");
    } else if (pkg.includes("spotify")) {
      root.style.setProperty("--glow-a", "rgba(34, 197, 94, 0.32)");
      root.style.setProperty("--glow-b", "rgba(20, 184, 166, 0.24)");
      root.style.setProperty("--glow-c", "rgba(16, 185, 129, 0.20)");
    } else if (pkg.includes("amazon") || pkg.includes("disney") || pkg.includes("plex")) {
      root.style.setProperty("--glow-a", "rgba(14, 165, 233, 0.34)");
      root.style.setProperty("--glow-b", "rgba(59, 130, 246, 0.24)");
      root.style.setProperty("--glow-c", "rgba(99, 102, 241, 0.20)");
    } else {
      root.style.setProperty("--glow-a", "rgba(56, 189, 248, 0.26)");
      root.style.setProperty("--glow-b", "rgba(217, 119, 6, 0.24)");
      root.style.setProperty("--glow-c", "rgba(99, 102, 241, 0.20)");
    }
  }

  const nativeRequests = new Map();
  let nativeReqSeq = 1;

  window.__onNativeApiResult = (reqId, ok, rawJson) => {
    const entry = nativeRequests.get(reqId);
    if (!entry) return;
    nativeRequests.delete(reqId);
    let parsed = {};
    try { parsed = rawJson ? JSON.parse(rawJson) : {}; } catch (_) {}
    if (ok) {
      entry.resolve(parsed);
    } else {
      entry.reject(new Error(parsed.error || "Operation failed"));
    }
  };

  window.__onNativeEvent = (rawJson) => {
    let msg;
    try { msg = typeof rawJson === "string" ? JSON.parse(rawJson) : rawJson; } catch (_) { return; }
    if (msg.type === "init" || msg.type === "store_updated") {
      applyPayload(msg.data);
    } else if (msg.type === "state") {
      state.tv = msg.state;
      renderStatus();
    } else if (msg.type === "bt_state") {
      state.bt = msg.bt || state.bt;
      renderBluetoothDevices();
      renderStatus();
    } else if (msg.type === "toast") {
      showToast(msg.message || "", msg.kind || "");
    } else if (msg.type === "error") {
      showToast(msg.error || "Command error", "error");
    }
  };

  function sendWS(obj) {
    if (isNativeApk) {
      try {
        window.AndroidBridge.sendCommand(JSON.stringify(obj));
        return true;
      } catch (err) {
        showToast(err.message || "Bridge error", "error");
        return false;
      }
    }
    if (state.ws && state.ws.readyState === WebSocket.OPEN) {
      state.ws.send(JSON.stringify(obj));
      return true;
    }
    showToast("Reconnecting to local remote server...", "error");
    return false;
  }

  function sendKey(key, direction = "SHORT") {
    haptic(direction === "START_LONG" ? 18 : 10);
    return sendWS({ type: "key", key, direction, transport: state.transport });
  }

  async function api(path, method = "GET", body = null) {
    if (isNativeApk) {
      const reqId = `req_${nativeReqSeq++}`;
      return new Promise((resolve, reject) => {
        nativeRequests.set(reqId, { resolve, reject });
        window.AndroidBridge.apiAsync(reqId, path, method, JSON.stringify(body || {}));
      });
    }
    const opts = { method, headers: {} };
    if (body !== null) {
      opts.headers["Content-Type"] = "application/json";
      opts.body = JSON.stringify(body);
    }
    const res = await fetch(path, opts);
    const data = await res.json().catch(() => ({}));
    if (!res.ok) {
      throw new Error(data.error || `Request failed (${res.status})`);
    }
    return data;
  }

  async function withLoading(btn, loadingText, fn) {
    if (!btn) return fn();
    const prevText = btn.textContent;
    btn.disabled = true;
    btn.textContent = loadingText;
    try {
      return await fn();
    } finally {
      btn.disabled = false;
      btn.textContent = prevText;
    }
  }

  function wireTwoStepDelete(btn, onConfirm) {
    let resetTimer = null;
    btn.addEventListener("click", async (e) => {
      e.stopPropagation();
      if (!btn.classList.contains("armed")) {
        btn.classList.add("armed");
        btn.textContent = "Confirm";
        clearTimeout(resetTimer);
        resetTimer = setTimeout(() => {
          btn.classList.remove("armed");
          btn.textContent = "Remove";
        }, 3000);
        return;
      }
      clearTimeout(resetTimer);
      btn.disabled = true;
      await onConfirm();
    });
  }

  const MT_CONTROLLERS = {
    placeNavRest: null,
    syncNavMirror: null,
    playNavSwitch: null,
    triggerBarJiggle: null,
    popBar: null,
    navLensDrag: null,
    navLensState: { animId: 0, jiggleId: 0, popId: 0, barScale: 1, dragging: false },
  };

  function applyGlassStyle(style, bloom, updateFrost = false) {
    const norm = style === "glassy" || style === "jelly" ? style : "frosted";
    state.mtStyle = norm;
    state.mtBloom = bloom || "white";
    localStorage.setItem("mt_glass_style", state.mtStyle);
    localStorage.setItem("mt_nav_bloom", state.mtBloom);

    document.body.classList.remove("mt-style-frosted", "mt-style-meetube", "mt-style-glassy", "mt-style-jelly");
    document.body.classList.add(`mt-style-${state.mtStyle}`);

    const tabbar = $(".tabbar");
    if (tabbar) {
      tabbar.classList.remove("style-frosted", "style-meetube", "style-glassy", "style-jelly");
      tabbar.classList.add(`style-${state.mtStyle}`);
    }

    const bloomEl = $("#nav-bloom");
    if (bloomEl) {
      bloomEl.classList.remove("bloom-white", "bloom-accent", "bloom-off");
      bloomEl.classList.add(`bloom-${state.mtBloom}`);
    }

    const badge = $("#mt-style-badge");
    if (badge) {
      badge.textContent =
        state.mtStyle === "glassy" ? "Glassy" : state.mtStyle === "jelly" ? "Minimal Jelly" : "Frosted";
    }

    $$("#mt-style-seg .seg-btn").forEach((b) => {
      const active = b.dataset.mtStyle === state.mtStyle;
      b.classList.toggle("active", active);
      b.setAttribute("aria-selected", active ? "true" : "false");
    });
    $$("#mt-bloom-seg .seg-btn").forEach((b) => {
      const active = b.dataset.mtBloom === state.mtBloom;
      b.classList.toggle("active", active);
      b.setAttribute("aria-selected", active ? "true" : "false");
    });
    syncSlider($("#mt-style-seg"), ".pill-slider", $("#mt-style-seg .seg-btn.active"), true);
    syncSlider($("#mt-bloom-seg"), ".pill-slider", $("#mt-bloom-seg .seg-btn.active"), true);

    if (updateFrost) {
      const targetFrost = state.mtStyle === "glassy" ? 3 : state.mtStyle === "jelly" ? 11 : 8;
      saveBackground({ frost: targetFrost });
    }
    if (MT_CONTROLLERS.placeNavRest) MT_CONTROLLERS.placeNavRest($(".tabbar .tab-btn.active"));
  }

  function syncSlider(container, sliderSel, activeBtn, animate = true) {
    if (!container || !activeBtn) return;
    const slider = container.querySelector(sliderSel);
    if (!slider) return;
    const width = activeBtn.offsetWidth;
    const left = activeBtn.offsetLeft;
    if (!width) return;
    if (!animate) {
      const prev = slider.style.transition;
      slider.style.transition = "none";
      slider.style.width = `${width}px`;
      slider.style.transform = `translate3d(${left}px, 0, 0)`;
      void slider.offsetWidth;
      slider.style.transition = prev;
      return;
    }
    slider.style.width = `${width}px`;
    slider.style.transform = `translate3d(${left}px, 0, 0)`;
    slider.classList.add("sliding");
    clearTimeout(slider._slideTimer);
    slider._slideTimer = setTimeout(() => slider.classList.remove("sliding"), 280);
  }

  function syncAllSliders(animate = false) {
    if (MT_CONTROLLERS.syncNavMirror) MT_CONTROLLERS.syncNavMirror();
    if (MT_CONTROLLERS.placeNavRest) MT_CONTROLLERS.placeNavRest($(".tabbar .tab-btn.active"));
    syncSlider($(".mode-switch"), ".pill-slider", $(".mode-btn.active"), animate);
    syncSlider($("#panel-keyboard .seg-toggle"), ".pill-slider", $("#panel-keyboard .seg-btn.active"), animate);
    syncSlider($("#ir-brand-group"), ".pill-slider", $("#ir-brand-group .seg-btn.active"), animate);
    syncSlider($("#mt-style-seg"), ".pill-slider", $("#mt-style-seg .seg-btn.active"), animate);
    syncSlider($("#mt-bloom-seg"), ".pill-slider", $("#mt-bloom-seg .seg-btn.active"), animate);
    syncSlider($("#transport-switcher"), ".pill-slider", $("#transport-switcher .seg-btn.active"), animate);
  }

  function setActivePanel(tabName, { slide = true, focusInput = false, fromCx = null, grown = false } = {}) {
    const prevBtn = $(".tabbar .tab-btn.active");
    let activeBtn = null;
    let changed = false;
    $$(".tabbar .tab-btn").forEach((b) => {
      const active = b.dataset.tab === tabName;
      if (active && !b.classList.contains("active")) changed = true;
      b.classList.toggle("active", active);
      b.setAttribute("aria-selected", active ? "true" : "false");
      if (active) activeBtn = b;
    });
    if (MT_CONTROLLERS.syncNavMirror) MT_CONTROLLERS.syncNavMirror();

    const swapPanelDom = () => {
      $$(".panel").forEach((p) => {
        const isTarget = p.id === `panel-${tabName}`;
        p.classList.toggle("active", isTarget);
      });
      if (tabName === "keyboard") {
        requestAnimationFrame(() =>
          syncSlider($("#panel-keyboard .seg-toggle"), ".pill-slider", $("#panel-keyboard .seg-btn.active"), false)
        );
        if (focusInput) {
          setTimeout(() => $("#tv-text-input")?.focus(), 60);
        }
      } else if (tabName === "tools") {
        $$(".ios-switch, .ios-range").forEach((el) => {
          el._syncMtSwitch?.();
          el._syncMtSlider?.();
        });
        syncSlider($("#ir-brand-group"), ".pill-slider", $("#ir-brand-group .seg-btn.active"), false);
        syncSlider($("#mt-style-seg"), ".pill-slider", $("#mt-style-seg .seg-btn.active"), false);
        syncSlider($("#mt-bloom-seg"), ".pill-slider", $("#mt-bloom-seg .seg-btn.active"), false);
      }
    };

    if (slide && activeBtn && (changed || grown) && MT_CONTROLLERS.playNavSwitch) {
      const startX =
        fromCx !== null ? fromCx : prevBtn ? prevBtn.offsetLeft + prevBtn.offsetWidth / 2 : activeBtn.offsetLeft + activeBtn.offsetWidth / 2;
      swapPanelDom();
      MT_CONTROLLERS.playNavSwitch(startX, activeBtn, grown, null);
    } else {
      swapPanelDom();
      if (MT_CONTROLLERS.placeNavRest) MT_CONTROLLERS.placeNavRest(activeBtn);
    }
    return changed;
  }

  function switchToTab(tabName, focusInput = false) {
    setActivePanel(tabName, { slide: true, focusInput });
  }

  // ---------- WebSocket / Native Bridge connection ----------
  function connectWS() {
    if (isNativeApk) {
      try {
        const initial = JSON.parse(window.AndroidBridge.getStatusJson());
        applyPayload(initial);
      } catch (_) {}
      state.wsReady = true;
      return;
    }
    const proto = location.protocol === "https:" ? "wss" : "ws";
    const ws = new WebSocket(`${proto}://${location.host}/ws`);
    state.ws = ws;

    ws.onopen = () => {
      state.wsReady = true;
    };

    ws.onmessage = (evt) => {
      let msg;
      try { msg = JSON.parse(evt.data); } catch (_) { return; }
      if (msg.type === "init" || msg.type === "store_updated") {
        applyPayload(msg.data);
      } else if (msg.type === "state") {
        state.tv = msg.state;
        renderStatus();
      } else if (msg.type === "error") {
        showToast(msg.error || "Command error", "error");
      }
    };

    ws.onclose = () => {
      state.wsReady = false;
      setTimeout(connectWS, 1500);
    };
  }

  function applyBackgroundVars(bg) {
    if (!bg) return;
    const root = document.documentElement;
    const blur = Number.isFinite(Number(bg.blur)) ? Number(bg.blur) : 14;
    const dim = Number.isFinite(Number(bg.dim)) ? Number(bg.dim) : 24;
    const frost = Number.isFinite(Number(bg.frost)) ? Number(bg.frost) : 8;
    root.style.setProperty("--bg-blur", `${blur}px`);
    root.style.setProperty("--bg-dim", (dim / 100).toFixed(2));
    root.style.setProperty("--frost-blur", `${frost}px`);
  }

  function applyBackground(bg) {
    if (!bg) return;
    state.background = bg;
    const layer = $("#custom-bg-layer");
    const ambient = $(".ambient-bg");

    const blur = Number.isFinite(Number(bg.blur)) ? Number(bg.blur) : 14;
    const dim = Number.isFinite(Number(bg.dim)) ? Number(bg.dim) : 24;
    const frost = Number.isFinite(Number(bg.frost)) ? Number(bg.frost) : 8;
    applyBackgroundVars(bg);

    const mode = bg.mode || "ambient";
    if (mode === "ambient") {
      layer.classList.remove("active");
      layer.style.backgroundImage = "";
      ambient.classList.remove("hidden-by-bg");
    } else if (mode === "preset") {
      const grad = BG_PRESETS[bg.preset] || BG_PRESETS.glacier;
      layer.style.backgroundImage = grad;
      layer.classList.add("active");
      ambient.classList.add("hidden-by-bg");
    } else if (mode === "gradient") {
      const c1 = bg.color1 || "#2563eb";
      const c2 = bg.color2 || "#06b6d4";
      layer.style.backgroundImage = `radial-gradient(circle at 20% 20%, ${c1} 0%, transparent 55%), radial-gradient(circle at 80% 80%, ${c2} 0%, transparent 58%), linear-gradient(155deg, ${c1} 0%, ${c2} 100%)`;
      layer.classList.add("active");
      ambient.classList.add("hidden-by-bg");
    } else if (mode === "url" && bg.image_url) {
      const safeUrl = String(bg.image_url).replace(/[\r\n"\\]/g, "");
      layer.style.backgroundImage = `url("${safeUrl}")`;
      layer.classList.add("active");
      ambient.classList.add("hidden-by-bg");
    } else if (mode === "upload" && bg.has_upload) {
      const ver = bg.upload_version || Date.now();
      layer.style.backgroundImage = `url("/api/background/image?v=${ver}")`;
      layer.classList.add("active");
      ambient.classList.add("hidden-by-bg");
    } else {
      layer.classList.remove("active");
      layer.style.backgroundImage = "";
      ambient.classList.remove("hidden-by-bg");
    }

    // Sync controls
    $$(".bg-preset-btn").forEach((btn) => {
      const match =
        (mode === "ambient" && btn.dataset.bgMode === "ambient") ||
        (mode === "preset" && btn.dataset.bgPreset === bg.preset);
      btn.classList.toggle("active", match);
    });
    if ($("#bg-color-1") && bg.color1) $("#bg-color-1").value = bg.color1;
    if ($("#bg-color-2") && bg.color2) $("#bg-color-2").value = bg.color2;
    if ($("#bg-url-input")) $("#bg-url-input").value = bg.image_url || "";
    if ($("#rng-bg-blur")) { $("#rng-bg-blur").value = blur; $("#rng-bg-blur")._syncMtSlider?.(); }
    if ($("#val-bg-blur")) $("#val-bg-blur").textContent = `${blur}px`;
    if ($("#rng-bg-dim")) { $("#rng-bg-dim").value = dim; $("#rng-bg-dim")._syncMtSlider?.(); }
    if ($("#val-bg-dim")) $("#val-bg-dim").textContent = `${dim}%`;
    if ($("#rng-frost")) { $("#rng-frost").value = frost; $("#rng-frost")._syncMtSlider?.(); }
    if ($("#val-frost")) $("#val-frost").textContent = `${frost}px`;

    const badgeLabels = {
      ambient: "App Aura",
      preset: (bg.preset || "Preset").replace(/^./, (c) => c.toUpperCase()),
      gradient: "Gradient",
      url: "Image URL",
      upload: "Custom Photo",
    };
    if ($("#bg-mode-badge")) {
      $("#bg-mode-badge").textContent = badgeLabels[mode] || "Custom";
    }
  }

  function applyIrBrand(brand) {
    const b = brand === "lg" ? "lg" : "samsung";
    state.ir.brand = b;
    localStorage.setItem("mt_ir_brand", b);
    $$("#ir-brand-group .seg-btn").forEach((btn) => {
      const active = btn.dataset.irBrand === b;
      btn.classList.toggle("active", active);
      btn.setAttribute("aria-selected", active ? "true" : "false");
    });
    syncSlider($("#ir-brand-group"), ".pill-slider", $("#ir-brand-group .seg-btn.active"), false);
  }

  function applyPayload(data) {
    state.tv = data.state;
    state.activeHost = data.active_host;
    state.devices = data.devices || [];
    state.defaultApps = data.default_apps || [];
    state.customApps = data.custom_apps || [];
    state.macros = data.macros || [];
    if (data.background) applyBackground(data.background);
    if (data.bt) state.bt = data.bt;
    if (data.ir) {
      const savedBrand = localStorage.getItem("mt_ir_brand");
      state.ir = {
        ...data.ir,
        brand: savedBrand || data.ir.brand || state.ir.brand || "samsung",
      };
      applyIrBrand(state.ir.brand);
    }
    if (data.transport) state.transport = data.transport;
    if (isNativeApk) {
      $("#transport-switcher")?.classList.remove("hidden");
      $("#btn-bt-quick")?.classList.toggle("hidden", !state.bt.supported);
      $("#ir-card")?.classList.toggle("hidden", !state.ir.hasEmitter);
      renderBluetoothDevices();
    }
    renderStatus();
    renderApps();
    renderMacros();
    renderSavedDevices();
    renderDiscoveredDevices();
    syncDeviceSettingsForm();
  }

  function renderStatus() {
    const tv = state.tv || {};
    const usingBt = isNativeApk && state.transport === "bt";
    updateAmbientTheme(usingBt ? { status: state.bt.connected ? "connected" : "disconnected", current_app: "" } : tv);
    const dot = $("#status-dot");
    const nameEl = $("#tv-name");
    const subEl = $("#tv-sub");

    if (usingBt) {
      dot.className = "status-dot " + (state.bt.connected ? "connected" : "disconnected");
      nameEl.textContent = state.bt.deviceName || "Bluetooth HID Remote";
      subEl.textContent = state.bt.connected ? "Bluetooth Mouse & Keyboard Active" : "Tap to connect paired Bluetooth TV";
      $("#chip-app-text").textContent = "BT HID";
      $("#chip-vol-text").textContent = state.bt.connected ? "Cursor Ready" : "Offline";
      $("#tp-feedback").textContent = "Mouse Trackpad";
      $("#tp-sub-label").textContent = "Move cursor · Tap Click · 2-Finger Back";
      $("#btn-reconnect").classList.add("hidden");
      $("#btn-ime-jump").classList.add("hidden");
      return;
    }

    $("#tp-feedback").textContent = "Touchpad";
    $("#tp-sub-label").textContent = "Swipe to navigate · Tap Select · 2-Finger Back";

    dot.className = "status-dot " + (tv.status || "disconnected");

    if (!tv.host) {
      nameEl.textContent = "No TV Connected";
      subEl.textContent = "Tap to discover or pair TV";
    } else {
      nameEl.textContent = tv.name || `Android TV (${tv.host})`;
      if (tv.status === "connected") {
        subEl.textContent = `${tv.host} · ${tv.is_on ? "Screen On" : "Standby"}`;
      } else if (tv.last_error) {
        subEl.textContent = tv.last_error;
      } else {
        subEl.textContent = `${tv.host} · ${tv.status}`;
      }
    }

    $("#chip-app-text").textContent = formatAppName(tv.current_app);

    const vol = tv.volume || {};
    if (vol.max > 0) {
      $("#chip-vol-text").textContent = vol.muted ? "Muted" : `${vol.level}/${vol.max}`;
    } else {
      $("#chip-vol-text").textContent = "—";
    }

    // Contextual Reconnect button only when disconnected or error
    const needsReconnect = Boolean(state.activeHost && tv.status !== "connected");
    $("#btn-reconnect").classList.toggle("hidden", !needsReconnect);

    // Contextual "Type on TV" quick pill when TV signals an active text box
    const imeLabel = tv.ime && tv.ime.label ? tv.ime.label : "";
    const imeJump = $("#btn-ime-jump");
    imeJump.classList.toggle("hidden", !imeLabel);
    if (imeLabel) {
      $("#ime-jump-text").textContent = `Type: ${imeLabel}`;
    }

    const imeBadge = $("#ime-indicator");
    if (imeLabel) {
      imeBadge.textContent = `Active: ${imeLabel}`;
    } else {
      imeBadge.textContent = tv.status === "connected" ? "Ready" : "Offline";
    }
    const modal = $("#device-modal");
    if (modal && !modal.classList.contains("hidden") && state.hasScanned) {
      renderDiscoveredDevices();
    }
  }

  function syncDeviceSettingsForm() {
    const dev = state.devices.find((d) => d.host === state.activeHost);
    if (!dev) return;
    $("#cfg-name").value = dev.name || "";
    $("#cfg-mac").value = dev.mac || "";
    $("#cfg-ime").checked = dev.enable_ime !== false;
    $("#cfg-ime")._syncMtSwitch?.();
  }

  // ---------- Key buttons (tap + hold + long-key) ----------
  function bindKeyButtons() {
    $$("[data-key]").forEach((btn) => {
      const key = btn.dataset.key;
      const supportsHold = btn.dataset.hold === "true";
      const longKey = btn.dataset.longKey || "";

      if (!supportsHold && !longKey) {
        btn.addEventListener("click", () => sendKey(key, "SHORT"));
        return;
      }

      let holdTimer = null;
      let holding = false;
      let pointerActive = false;

      const clearHold = (sendEnd) => {
        clearTimeout(holdTimer);
        holdTimer = null;
        if (sendEnd && holding && supportsHold) {
          sendKey(key, "END_LONG");
        }
        holding = false;
        pointerActive = false;
      };

      btn.addEventListener("pointerdown", (e) => {
        if (e.button !== 0 && e.pointerType === "mouse") return;
        pointerActive = true;
        holding = false;
        btn.setPointerCapture(e.pointerId);
        holdTimer = setTimeout(() => {
          if (!pointerActive) return;
          holding = true;
          if (longKey) {
            sendKey(longKey, "SHORT");
          } else if (supportsHold) {
            sendKey(key, "START_LONG");
          }
        }, 420);
      });

      btn.addEventListener("pointerup", () => {
        if (!pointerActive) return;
        if (!holding) {
          sendKey(key, "SHORT");
          clearHold(false);
        } else {
          clearHold(true);
        }
      });

      btn.addEventListener("pointercancel", () => clearHold(true));
    });
  }

  // ---------- Touchpad Gesture Engine ----------
  function bindTouchpad() {
    const pad = $("#touchpad");
    const scrollStrip = $("#scroll-strip");
    const glow = $("#touch-glow");
    const edgeFlash = $("#edge-flash");
    const feedbackEl = $("#tp-feedback");

    let activePointers = new Map();
    let maxPointers = 0;
    let startX = 0;
    let startY = 0;
    let accumX = 0;
    let accumY = 0;
    let moved = false;
    let longPressTimer = null;
    let longPressing = false;
    let singleTapTimer = null;
    let pendingSingleTap = false;
    let flashTimer = null;

    function flushPendingSingleTap() {
      if (!pendingSingleTap) return;
      pendingSingleTap = false;
      clearTimeout(singleTapTimer);
      singleTapTimer = null;
      sendKey("DPAD_CENTER", "SHORT");
      flashRim("ok", "OK");
    }

    function flashRim(edgeClass, label = "") {
      edgeFlash.className = `edge-flash ${edgeClass}`;
      if (label) feedbackEl.textContent = label;
      clearTimeout(flashTimer);
      flashTimer = setTimeout(() => {
        edgeFlash.className = "edge-flash";
        feedbackEl.textContent = (isNativeApk && state.transport === "bt") ? "Mouse Trackpad" : "Touchpad";
      }, 240);
    }

    function updateGlow(clientX, clientY, visible) {
      const rect = pad.getBoundingClientRect();
      glow.style.left = `${clientX - rect.left}px`;
      glow.style.top = `${clientY - rect.top}px`;
      glow.classList.toggle("active", visible);
    }

    pad.addEventListener("pointerdown", (e) => {
      if (e.target === scrollStrip || scrollStrip.contains(e.target)) return;
      pad.setPointerCapture(e.pointerId);
      activePointers.set(e.pointerId, { x: e.clientX, y: e.clientY });
      maxPointers = Math.max(maxPointers, activePointers.size);

      if (activePointers.size === 1 && maxPointers === 1) {
        if (pendingSingleTap) {
          clearTimeout(singleTapTimer);
          singleTapTimer = null;
        }
        startX = e.clientX;
        startY = e.clientY;
        accumX = 0;
        accumY = 0;
        moved = false;
        longPressing = false;
        updateGlow(e.clientX, e.clientY, true);

        clearTimeout(longPressTimer);
        longPressTimer = setTimeout(() => {
          if (!moved && activePointers.size === 1 && maxPointers === 1) {
            flushPendingSingleTap();
            longPressing = true;
            if (isNativeApk && state.transport === "bt") {
              sendWS({ type: "bt_mouse", dx: 0, dy: 0, buttons: 2, wheel: 0 });
              sendWS({ type: "bt_mouse", dx: 0, dy: 0, buttons: 0, wheel: 0 });
              flashRim("back", "Right Click");
            } else {
              sendKey("DPAD_CENTER", "START_LONG");
              flashRim("ok", "Hold");
            }
          }
        }, 460);
      } else {
        moved = false;
        clearTimeout(longPressTimer);
        flushPendingSingleTap();
      }
    });

    pad.addEventListener("pointermove", (e) => {
      const prev = activePointers.get(e.pointerId);
      if (!prev) return;
      const dx = e.clientX - prev.x;
      const dy = e.clientY - prev.y;
      activePointers.set(e.pointerId, { x: e.clientX, y: e.clientY });

      if (activePointers.size === 1 && maxPointers === 1 && !longPressing) {
        updateGlow(e.clientX, e.clientY, true);
        if (Math.hypot(e.clientX - startX, e.clientY - startY) > 10) {
          moved = true;
          clearTimeout(longPressTimer);
          flushPendingSingleTap();
        }

        if (isNativeApk && state.transport === "bt") {
          const gain = state.swipeStepPx <= 24 ? 1.85 : state.swipeStepPx >= 56 ? 0.85 : 1.3;
          const mx = Math.max(-120, Math.min(120, Math.round(dx * gain)));
          const my = Math.max(-120, Math.min(120, Math.round(dy * gain)));
          if (mx !== 0 || my !== 0) {
            sendWS({ type: "bt_mouse", dx: mx, dy: my, buttons: 0, wheel: 0 });
          }
          return;
        }

        accumX += dx;
        accumY += dy;
        const step = state.swipeStepPx;

        if (Math.abs(accumX) >= step || Math.abs(accumY) >= step) {
          if (Math.abs(accumX) >= Math.abs(accumY)) {
            if (accumX > 0) {
              sendKey("DPAD_RIGHT", "SHORT");
              flashRim("right");
            } else {
              sendKey("DPAD_LEFT", "SHORT");
              flashRim("left");
            }
          } else {
            if (accumY > 0) {
              sendKey("DPAD_DOWN", "SHORT");
              flashRim("bottom");
            } else {
              sendKey("DPAD_UP", "SHORT");
              flashRim("top");
            }
          }
          accumX = 0;
          accumY = 0;
        }
      }
    });

    function onPointerEnd(e) {
      if (!activePointers.has(e.pointerId)) return;
      activePointers.delete(e.pointerId);
      clearTimeout(longPressTimer);

      if (activePointers.size === 0) {
        glow.classList.remove("active");
        if (longPressing) {
          if (!(isNativeApk && state.transport === "bt")) {
            sendKey("DPAD_CENTER", "END_LONG");
          }
          longPressing = false;
        } else if (!moved) {
          if (isNativeApk && state.transport === "bt") {
            flushPendingSingleTap();
            if (maxPointers >= 2) {
              sendKey("BACK", "SHORT");
              flashRim("back", "Back");
            } else {
              sendWS({ type: "bt_mouse", dx: 0, dy: 0, buttons: 1, wheel: 0 });
              sendWS({ type: "bt_mouse", dx: 0, dy: 0, buttons: 0, wheel: 0 });
              flashRim("ok", "Click");
            }
          } else if (maxPointers >= 2) {
            flushPendingSingleTap();
            sendKey("BACK", "SHORT");
            flashRim("back", "Back");
          } else if (pendingSingleTap) {
            pendingSingleTap = false;
            clearTimeout(singleTapTimer);
            singleTapTimer = null;
            sendKey("MEDIA_PLAY_PAUSE", "SHORT");
            flashRim("ok", "Play / Pause");
          } else {
            pendingSingleTap = true;
            singleTapTimer = setTimeout(() => {
              pendingSingleTap = false;
              singleTapTimer = null;
              sendKey("DPAD_CENTER", "SHORT");
              flashRim("ok", "OK");
            }, 240);
          }
        }
        maxPointers = 0;
      }
    }

    pad.addEventListener("pointerup", onPointerEnd);
    pad.addEventListener("pointercancel", onPointerEnd);

    // Edge scroll strip
    let scrollY = 0;
    let scrollAccum = 0;
    let scrollActive = false;

    scrollStrip.addEventListener("pointerdown", (e) => {
      e.stopPropagation();
      scrollStrip.setPointerCapture(e.pointerId);
      scrollActive = true;
      scrollY = e.clientY;
      scrollAccum = 0;
    });
    scrollStrip.addEventListener("pointermove", (e) => {
      if (!scrollActive) return;
      const dy = e.clientY - scrollY;
      scrollY = e.clientY;
      scrollAccum += dy;
      if (Math.abs(scrollAccum) >= 28) {
        if (isNativeApk && state.transport === "bt") {
          const wheel = scrollAccum > 0 ? -1 : 1;
          sendWS({ type: "bt_mouse", dx: 0, dy: 0, buttons: 0, wheel });
          flashRim(scrollAccum > 0 ? "bottom" : "top");
        } else if (scrollAccum > 0) {
          sendKey("DPAD_DOWN", "SHORT");
          flashRim("bottom");
        } else {
          sendKey("DPAD_UP", "SHORT");
          flashRim("top");
        }
        scrollAccum = 0;
      }
    });
    const endScroll = () => { scrollActive = false; };
    scrollStrip.addEventListener("pointerup", endScroll);
    scrollStrip.addEventListener("pointercancel", endScroll);

    // Sensitivity buttons
    $$(".sens-btn").forEach((b) => {
      b.addEventListener("click", () => {
        $$(".sens-btn").forEach((x) => {
          const on = x === b;
          x.classList.toggle("active", on);
          x.setAttribute("aria-pressed", on ? "true" : "false");
        });
        state.swipeStepPx = Number(b.dataset.sens || 38);
      });
    });
  }

  // ---------- Tabs & Navigation Mode (GlassNavBar + NavLens + NavBloom) ----------
  function bindTabs() {
    const tabbarWrap = $("#tabbar-wrap");
    const tabbar = $(".tabbar");
    const tabBtns = $$(".tabbar .tab-btn");
    const navBloom = $("#nav-bloom");
    const navRestPill = $("#nav-rest-pill");
    const navLens = $("#nav-lens");
    const navLensMirror = $("#nav-lens-mirror");
    let suppressClickUntil = 0;

    const btnCenterInBar = (b) => b.offsetLeft + b.offsetWidth / 2;

    const syncNavMirror = () => {};

    const placeNavRest = (activeBtn) => {
      if (!activeBtn || !tabbar) return;
      const cx = btnCenterInBar(activeBtn);
      if (navRestPill) {
        navRestPill.style.width = `${Math.max(24, activeBtn.offsetWidth - 4)}px`;
        navRestPill.style.transform = `translate3d(${activeBtn.offsetLeft + 2}px, 0, 0)`;
      }
      if (navBloom) {
        navBloom.style.transform = `translate3d(${cx}px, -50%, 0)`;
      }
    };

    // Keep tabbar transform fixed with zero whole-bar wobble or zoom bounce
    const triggerBarJiggle = (_direction) => {
      if (!tabbar) return;
      cancelAnimationFrame(MT_CONTROLLERS.navLensState.jiggleId);
      cancelAnimationFrame(MT_CONTROLLERS.navLensState.popId);
      MT_CONTROLLERS.navLensState.barScale = 1;
      tabbar.style.transform = "translate3d(0,0,0)";
    };

    const popBar = (_out) => {
      triggerBarJiggle(0);
    };

    const computeLensBox = (refBtn) => {
      const glassy = state.mtStyle === "glassy";
      const barH = tabbar.offsetHeight || 58;
      const th = refBtn.offsetHeight || 46;
      const tw = refBtn.offsetWidth || 80;
      const h = barH + (glassy ? 14 : 8);
      let w = tw + (glassy ? 18 : 10);
      if (glassy) w = Math.max(w, Math.round(h * 1.45));
      return { w, h, tw, th };
    };

    const renderLensFrame = (cx, w, h, sx, sy, alpha) => {
      if (!navLens || !tabbar) return;
      const cy = tabbar.offsetHeight / 2;
      const left = cx - w / 2;
      const top = cy - h / 2;
      navLens.style.width = `${w}px`;
      navLens.style.height = `${h}px`;
      navLens.style.visibility = "visible";
      navLens.style.opacity = alpha.toFixed(3);
      navLens.style.transform = `translate3d(${left.toFixed(2)}px, ${top.toFixed(2)}px, 0) scale(${sx.toFixed(4)}, ${sy.toFixed(4)})`;

      if (navBloom) {
        navBloom.style.transform = `translate3d(${cx.toFixed(2)}px, -50%, 0)`;
      }
    };

    // Critically damped smooth glide (dampingRatio = 1.0, zero overshoot / zero jiggle)
    const playNavSwitch = (fromCx, toBtn, grown, onSettled) => {
      if (!tabbar || !navLens || !toBtn) {
        onSettled?.();
        return;
      }
      const toCx = btnCenterInBar(toBtn);
      triggerBarJiggle(0);

      if (state.mtStyle === "jelly") {
        onSettled?.();
        const spring = new MtSpring(fromCx, toCx, 0, 620, 1.0, 0.5);
        const dur = Math.max(200, spring.durationMs);
        const t0 = performance.now();
        cancelAnimationFrame(MT_CONTROLLERS.navLensState.animId);
        const stepJelly = (now) => {
          const u = clamp01((now - t0) / dur);
          const cx = fromCx + (toCx - fromCx) * spring.getInterpolation(u);
          if (navBloom) navBloom.style.transform = `translate3d(${cx.toFixed(2)}px, -50%, 0)`;
          if (u < 1) MT_CONTROLLERS.navLensState.animId = requestAnimationFrame(stepJelly);
        };
        MT_CONTROLLERS.navLensState.animId = requestAnimationFrame(stepJelly);
        return;
      }

      cancelAnimationFrame(MT_CONTROLLERS.navLensState.animId);
      clearTimeout(MT_CONTROLLERS.navLensState.timerFallback);
      tabbar.classList.add("lens-active");

      const { w, h, tw, th } = computeLensBox(toBtn);
      const restX = (tw - 4) / w;
      const restY = th / h;
      const glide = new MtSpring(0, 1, 0, 860, 1.0, 0.004);
      const glideMs = Math.max(1, glide.durationMs);
      const settleAt = 10 + Math.round(glideMs * 0.72);
      const total = settleAt + 110;
      let settledFired = false;

      const t0 = performance.now();
      const finishSwitch = () => {
        clearTimeout(MT_CONTROLLERS.navLensState.timerFallback);
        navLens.style.visibility = "hidden";
        navLens.style.opacity = "0";
        tabbar.classList.remove("lens-active");
        if (!settledFired) {
          settledFired = true;
          onSettled?.();
        }
        placeNavRest(toBtn);
      };

      const frame = (now) => {
        const ms = Math.max(0, now - t0);
        if (ms >= total) {
          finishSwitch();
          return;
        }
        const grow = grown ? 1 : easeEmphasizedDecel(clamp01(ms / 75));
        const travel = clamp01((ms - 10) / glideMs);
        const settle = easeStandard(clamp01((ms - settleAt) / 110));
        const presence = grow * (1 - settle);

        const cx = fromCx + (toCx - fromCx) * glide.getInterpolation(travel);
        const sx = lerp(restX, 1, presence);
        const sy = lerp(restY, 1, presence);
        renderLensFrame(cx, w, h, sx, sy, clamp01(presence * 1.45));
        MT_CONTROLLERS.navLensState.animId = requestAnimationFrame(frame);
      };
      frame(t0 + (grown ? 0 : 12));
      MT_CONTROLLERS.navLensState.timerFallback = setTimeout(finishSwitch, total + 30);
    };

    MT_CONTROLLERS.placeNavRest = placeNavRest;
    MT_CONTROLLERS.syncNavMirror = syncNavMirror;
    MT_CONTROLLERS.playNavSwitch = playNavSwitch;
    MT_CONTROLLERS.triggerBarJiggle = triggerBarJiggle;
    MT_CONTROLLERS.popBar = popBar;

    tabBtns.forEach((btn) => {
      btn.addEventListener("click", () => {
        if (Date.now() < suppressClickUntil) return;
        switchToTab(btn.dataset.tab);
      });
    });

    if (tabbar && tabbarWrap) {
      let pointerId = null;
      let startX = 0;
      let dragging = false;
      let downBtn = null;
      let currentCx = 0;
      let dragOverBtn = null;

      const nearestTabBtn = (cx) => {
        let best = tabBtns[0];
        let bestDist = Infinity;
        tabBtns.forEach((b) => {
          const dist = Math.abs(cx - btnCenterInBar(b));
          if (dist < bestDist) {
            bestDist = dist;
            best = b;
          }
        });
        return best;
      };

      tabbar.addEventListener("pointerdown", (e) => {
        if (e.button !== 0 && e.pointerType === "mouse") return;
        pointerId = e.pointerId;
        startX = e.clientX;
        dragging = false;
        dragOverBtn = null;
        downBtn = e.target.closest(".tab-btn");
        try { tabbar.setPointerCapture(e.pointerId); } catch (_) {}
      });

      tabbar.addEventListener("pointermove", (e) => {
        if (e.pointerId !== pointerId) return;
        const dxTotal = e.clientX - startX;
        if (!dragging && Math.abs(dxTotal) > 6) {
          dragging = true;
          cancelAnimationFrame(MT_CONTROLLERS.navLensState.animId);
          if (state.mtStyle !== "jelly") tabbar.classList.add("lens-active");
          haptic(14);
        }
        if (!dragging) return;

        const rect = tabbar.getBoundingClientRect();
        const minCx = btnCenterInBar(tabBtns[0]);
        const maxCx = btnCenterInBar(tabBtns[tabBtns.length - 1]);
        const rawCx = e.clientX - rect.left;
        currentCx = Math.max(minCx - 10, Math.min(maxCx + 10, rawCx));

        const overBtn = nearestTabBtn(currentCx);
        if (overBtn !== dragOverBtn) {
          if (dragOverBtn) dragOverBtn.classList.remove("pop-hover");
          if (overBtn) overBtn.classList.add("pop-hover");
          dragOverBtn = overBtn;
          haptic(12);
        }

        if (state.mtStyle === "jelly") {
          if (navBloom) navBloom.style.transform = `translate3d(${currentCx.toFixed(2)}px, -50%, 0)`;
        } else {
          const refBtn = overBtn || tabBtns[0];
          const { w, h } = computeLensBox(refBtn);
          renderLensFrame(currentCx, w, h, 1, 1, 1);
        }
      });

      const endScrub = (e) => {
        if (e.pointerId !== pointerId) return;
        pointerId = null;
        const cancelled = e.type === "pointercancel";
        suppressClickUntil = Date.now() + 450;

        if (dragOverBtn) {
          dragOverBtn.classList.remove("pop-hover");
          dragOverBtn = null;
        }

        if (dragging) {
          const targetBtn = nearestTabBtn(currentCx);
          dragging = false;
          if (!cancelled && targetBtn) {
            setActivePanel(targetBtn.dataset.tab, {
              slide: true,
              fromCx: currentCx,
              grown: state.mtStyle !== "jelly",
            });
          } else {
            tabbar.classList.remove("lens-active");
            if (navLens) {
              navLens.style.visibility = "hidden";
              navLens.style.opacity = "0";
            }
            placeNavRest($(".tabbar .tab-btn.active"));
          }
        } else if (!cancelled && downBtn) {
          switchToTab(downBtn.dataset.tab);
        }
        downBtn = null;
      };

      tabbar.addEventListener("pointerup", endScrub);
      tabbar.addEventListener("pointercancel", endScrub);
    }

    $("#btn-quick-kbd").addEventListener("click", () => switchToTab("keyboard", true));
    $("#btn-ime-jump").addEventListener("click", () => switchToTab("keyboard", true));

    $$(".mode-btn").forEach((btn) => {
      btn.addEventListener("click", () => {
        const nav = btn.dataset.nav;
        $$(".mode-btn").forEach((b) => {
          const active = b === btn;
          b.classList.toggle("active", active);
          b.setAttribute("aria-selected", active ? "true" : "false");
        });
        syncSlider($(".mode-switch"), ".pill-slider", btn, true);
        const isPad = nav === "touchpad";
        $("#nav-touchpad").classList.toggle("hidden", !isPad);
        $("#nav-dpad").classList.toggle("hidden", isPad);
        $("#sens-group").classList.toggle("hidden", !isPad);
      });
    });
  }

  // ---------- Critically Damped GlassSwitch & GlassSlider ----------
  function upgradeGlassSwitches() {
    const SNAP = [0.28, 1.0];
    const PRESS = [0.20, 1.0];
    const SETTLE = [0.28, 1.0];

    $$(".ios-switch").forEach((input) => {
      if (input.dataset.mtUpgraded) return;
      input.dataset.mtUpgraded = "1";
      input.classList.add("mt-hidden");

      const wrap = document.createElement("span");
      wrap.className = "mt-switch";
      wrap.setAttribute("role", "switch");
      wrap.setAttribute("aria-checked", input.checked ? "true" : "false");
      wrap.innerHTML = '<span class="mt-switch-track"></span><span class="mt-switch-knob"></span>';
      input.parentNode.insertBefore(wrap, input.nextSibling);

      const trackEl = wrap.querySelector(".mt-switch-track");
      const knobEl = wrap.querySelector(".mt-switch-knob");

      let pos = input.checked ? 1 : 0;
      let lift = 0;
      let colorMix = pos;
      let anims = {};
      let animRaf = 0;
      let dropTimer = 0;

      const draw = () => {
        const offRgb = [58, 58, 63];
        const onRgb = [52, 199, 89];
        const c = clamp01(colorMix);
        const r = Math.round(lerp(offRgb[0], onRgb[0], c));
        const g = Math.round(lerp(offRgb[1], onRgb[1], c));
        const b = Math.round(lerp(offRgb[2], onRgb[2], c));
        trackEl.style.backgroundColor = `rgb(${r},${g},${b})`;

        const glass = clamp01(lift);
        const s = 0.655 + (1 - 0.655) * lift;
        const cx = 21 + 22 * pos;
        const alpha = (255 - 215 * glass) / 255;

        knobEl.style.transform = `translate3d(${(cx - 29).toFixed(2)}px, -50%, 0) scale(${s.toFixed(4)}, ${s.toFixed(4)})`;
        knobEl.style.backgroundColor = `rgba(255,255,255,${alpha.toFixed(3)})`;
        knobEl.style.borderColor = `rgba(255,255,255,${(0.92 * glass).toFixed(3)})`;
        knobEl.style.setProperty("--glint-a", (0.48 * glass).toFixed(3));
        knobEl.style.boxShadow = `0 ${(1 + 2 * glass).toFixed(1)}px ${(3 + 5 * glass).toFixed(1)}px rgba(0,0,0,${(0.14 + 0.08 * glass).toFixed(2)})`;
      };

      const startLoop = () => {
        if (animRaf) return;
        const tick = (now) => {
          let active = false;
          for (const k of ["pos", "lift", "color"]) {
            const a = anims[k];
            if (!a) continue;
            const u = clamp01((now - a.t0) / a.dur);
            const val = a.from + (a.to - a.from) * a.spring.getInterpolation(u);
            if (k === "pos") pos = val;
            else if (k === "lift") lift = val;
            else colorMix = val;
            if (u < 1) active = true;
            else delete anims[k];
          }
          draw();
          if (active) animRaf = requestAnimationFrame(tick);
          else animRaf = 0;
        };
        animRaf = requestAnimationFrame(tick);
      };

      const runSpring = (key, curVal, targetVal, cfg) => {
        const sp = new MtSpring(curVal, targetVal, 0, springResponseToStiffness(cfg[0]), cfg[1], 0.001);
        anims[key] = { from: curVal, to: targetVal, spring: sp, t0: performance.now(), dur: Math.max(1, sp.durationMs) };
        startLoop();
      };

      const settleChecked = (checked, pulseLift = true) => {
        const target = checked ? 1 : 0;
        wrap.setAttribute("aria-checked", checked ? "true" : "false");
        runSpring("pos", pos, target, SNAP);
        runSpring("color", colorMix, target, [0.25, 1.0]);
        if (pulseLift) {
          clearTimeout(dropTimer);
          runSpring("lift", lift, 1, PRESS);
          dropTimer = setTimeout(() => runSpring("lift", lift, 0, SETTLE), 220);
        } else {
          runSpring("lift", lift, 0, SETTLE);
        }
      };

      input._syncMtSwitch = () => {
        const tgt = input.checked ? 1 : 0;
        wrap.setAttribute("aria-checked", input.checked ? "true" : "false");
        if (Math.abs(pos - tgt) > 0.01) settleChecked(input.checked, true);
        else draw();
      };
      input.addEventListener("change", () => settleChecked(input.checked, true));

      let pid = null;
      let downX = 0;
      let fromP = 0;
      let moved = false;
      wrap.addEventListener("pointerdown", (e) => {
        e.preventDefault();
        e.stopPropagation();
        pid = e.pointerId;
        downX = e.clientX;
        fromP = input.checked ? 1 : 0;
        moved = false;
        clearTimeout(dropTimer);
        try { wrap.setPointerCapture(pid); } catch (_) {}
        runSpring("lift", lift, 1, PRESS);
      });
      wrap.addEventListener("pointermove", (e) => {
        if (e.pointerId !== pid) return;
        const dx = e.clientX - downX;
        if (!moved && Math.abs(dx) > 5) moved = true;
        if (!moved) return;
        const clamped = clamp01(fromP + dx / 22);
        pos = clamped;
        colorMix = clamped;
        draw();
      });
      const finish = (e) => {
        if (e.pointerId !== pid) return;
        pid = null;
        e.preventDefault();
        e.stopPropagation();
        const nextChecked = moved ? pos >= (fromP > 0.5 ? 0.3 : 0.7) : !input.checked;
        if (nextChecked !== input.checked) {
          input.checked = nextChecked;
          input.dispatchEvent(new Event("change", { bubbles: true }));
          haptic(10);
        } else {
          settleChecked(input.checked, false);
        }
      };
      wrap.addEventListener("pointerup", finish);
      wrap.addEventListener("pointercancel", finish);
      draw();
    });
  }

  function upgradeGlassSliders() {
    const DRAG = [0.12, 1.0];
    const PRESS = [0.20, 1.0];
    const SETTLE = [0.28, 1.0];

    $$(".ios-range").forEach((input) => {
      if (input.dataset.mtUpgraded) return;
      input.dataset.mtUpgraded = "1";
      input.classList.add("mt-hidden");

      const wrap = document.createElement("div");
      wrap.className = "mt-slider";
      wrap.innerHTML = '<div class="mt-slider-rail"><div class="mt-slider-fill"></div></div><div class="mt-slider-knob"></div>';
      input.parentNode.insertBefore(wrap, input.nextSibling);

      const fillEl = wrap.querySelector(".mt-slider-fill");
      const knobEl = wrap.querySelector(".mt-slider-knob");

      const getFrac = () => {
        const min = Number(input.min || 0);
        const max = Number(input.max || 100);
        return clamp01((Number(input.value) - min) / Math.max(1, max - min));
      };

      let pos = getFrac();
      let lift = 0;
      let anims = {};
      let raf = 0;

      const draw = () => {
        const width = wrap.clientWidth || 280;
        const inset = 19;
        const travel = Math.max(1, width - inset * 2);
        const cx = inset + travel * pos;
        const fillPct = (cx / width) * 100;
        fillEl.style.width = `${clamp01(pos) * 100}%`;

        const glass = clamp01(lift);
        const s = 0.655 + (1 - 0.655) * lift;
        const alpha = (255 - 215 * glass) / 255;

        knobEl.style.transform = `translate3d(${(cx - 29).toFixed(2)}px, -50%, 0) scale(${s.toFixed(4)}, ${s.toFixed(4)})`;
        knobEl.style.backgroundColor = `rgba(255,255,255,${alpha.toFixed(3)})`;
        knobEl.style.borderColor = `rgba(255,255,255,${(0.92 * glass).toFixed(3)})`;
        knobEl.style.setProperty("--glint-a", (0.48 * glass).toFixed(3));
        knobEl.style.boxShadow = `0 ${(1 + 2 * glass).toFixed(1)}px ${(3 + 5 * glass).toFixed(1)}px rgba(0,0,0,${(0.16 + 0.10 * glass).toFixed(2)})`;
        fillEl.dataset.pct = fillPct.toFixed(1);
      };

      const startLoop = () => {
        if (raf) return;
        const tick = (now) => {
          let active = false;
          for (const k of ["pos", "lift"]) {
            const a = anims[k];
            if (!a) continue;
            const u = clamp01((now - a.t0) / a.dur);
            const val = a.from + (a.to - a.from) * a.spring.getInterpolation(u);
            if (k === "pos") pos = val;
            else lift = val;
            if (u < 1) active = true;
            else delete anims[k];
          }
          draw();
          if (active) raf = requestAnimationFrame(tick);
          else raf = 0;
        };
        raf = requestAnimationFrame(tick);
      };

      const runSpring = (key, cur, tgt, cfg) => {
        const sp = new MtSpring(cur, tgt, 0, springResponseToStiffness(cfg[0]), cfg[1], 0.001);
        anims[key] = { from: cur, to: tgt, spring: sp, t0: performance.now(), dur: Math.max(1, sp.durationMs) };
        startLoop();
      };

      input._syncMtSlider = () => {
        if (pid !== null || anims.pos) return;
        pos = getFrac();
        draw();
      };

      let pid = null;
      const updateFromClientX = (clientX, finalCommit = false) => {
        const rect = wrap.getBoundingClientRect();
        const inset = 19;
        const frac = clamp01((clientX - rect.left - inset) / Math.max(1, rect.width - inset * 2));
        const min = Number(input.min || 0);
        const max = Number(input.max || 100);
        const nextVal = Math.round(min + frac * (max - min));
        if (String(nextVal) !== String(input.value)) {
          input.value = String(nextVal);
          input.dispatchEvent(new Event("input", { bubbles: true }));
        }
        runSpring("pos", pos, frac, DRAG);
        if (finalCommit) {
          input.dispatchEvent(new Event("change", { bubbles: true }));
        }
      };

      wrap.addEventListener("pointerdown", (e) => {
        pid = e.pointerId;
        try { wrap.setPointerCapture(pid); } catch (_) {}
        haptic(8);
        runSpring("lift", lift, 1, PRESS);
        updateFromClientX(e.clientX, false);
      });
      wrap.addEventListener("pointermove", (e) => {
        if (e.pointerId !== pid) return;
        updateFromClientX(e.clientX, false);
      });
      const finish = (e) => {
        if (e.pointerId !== pid) return;
        pid = null;
        runSpring("lift", lift, 0, SETTLE);
        updateFromClientX(e.clientX, true);
      };
      wrap.addEventListener("pointerup", finish);
      wrap.addEventListener("pointercancel", finish);
      if (typeof ResizeObserver !== "undefined") {
        new ResizeObserver(() => draw()).observe(wrap);
      }
      requestAnimationFrame(draw);
    });
  }

  function bindGlassPress() {
    const sel = ".ctrl-btn, .media-btn, .device-pill, .icon-btn";
    document.addEventListener("pointerdown", (e) => {
      const target = e.target.closest?.(sel);
      if (target) target.classList.add("is-pressed");
    }, { passive: true });
    const release = () => $$(".is-pressed").forEach((el) => el.classList.remove("is-pressed"));
    document.addEventListener("pointerup", release, { passive: true });
    document.addEventListener("pointercancel", release, { passive: true });
  }

  // ---------- Keyboard & Live Typing ----------
  function bindKeyboardPanel() {
    $$("#panel-keyboard .seg-btn").forEach((btn) => {
      btn.addEventListener("click", () => {
        $$("#panel-keyboard .seg-btn").forEach((b) => {
          const active = b === btn;
          b.classList.toggle("active", active);
          b.setAttribute("aria-selected", active ? "true" : "false");
        });
        syncSlider($("#panel-keyboard .seg-toggle"), ".pill-slider", btn, true);
        state.textMode = btn.dataset.textmode || "ime";
      });
    });

    const input = $("#tv-text-input");
    const liveChk = $("#chk-live-type");

    let prevValue = "";
    let isComposing = false;
    const syncLiveDiff = () => {
      if (!liveChk.checked) {
        prevValue = input.value;
        return;
      }
      const cur = input.value;
      const prevChars = Array.from(prevValue);
      const curChars = Array.from(cur);
      let prefix = 0;
      const minLen = Math.min(prevChars.length, curChars.length);
      while (prefix < minLen && prevChars[prefix] === curChars[prefix]) {
        prefix++;
      }
      const toDelete = prevChars.length - prefix;
      const toAdd = curChars.slice(prefix).join("");
      for (let i = 0; i < toDelete; i++) {
        sendKey("DEL", "SHORT");
      }
      if (toAdd) {
        sendWS({ type: "text", text: toAdd, mode: state.textMode, transport: state.transport });
      }
      prevValue = cur;
    };

    input.addEventListener("compositionstart", () => { isComposing = true; });
    input.addEventListener("compositionend", () => {
      isComposing = false;
      syncLiveDiff();
    });
    input.addEventListener("input", (e) => {
      if (isComposing || e.isComposing) return;
      syncLiveDiff();
    });

    input.addEventListener("keydown", (e) => {
      if (liveChk.checked && e.key === "Backspace" && input.value === "") {
        e.preventDefault();
        sendKey("DEL", "SHORT");
      }
    });

    $("#text-form").addEventListener("submit", (e) => {
      e.preventDefault();
      isComposing = false;
      if (liveChk.checked) {
        syncLiveDiff();
        sendKey("ENTER", "SHORT");
        input.value = "";
        prevValue = "";
        return;
      }
      const text = input.value;
      if (!text) {
        sendKey("ENTER", "SHORT");
        return;
      }
      sendWS({ type: "text", text, mode: state.textMode, transport: state.transport });
      input.value = "";
      prevValue = "";
    });

    window.addEventListener("keydown", (e) => {
      const modal = $("#device-modal");
      if (modal && !modal.classList.contains("hidden")) {
        if (e.key === "Escape") {
          e.preventDefault();
          closeModal();
        }
        return;
      }
      const activeEl = document.activeElement;
      const tag = (activeEl?.tagName || "").toLowerCase();
      if (
        tag === "input" ||
        tag === "textarea" ||
        tag === "button" ||
        tag === "select" ||
        activeEl?.closest?.('[role="button"], button, select')
      ) {
        return;
      }
      const map = {
        ArrowUp: "DPAD_UP",
        ArrowDown: "DPAD_DOWN",
        ArrowLeft: "DPAD_LEFT",
        ArrowRight: "DPAD_RIGHT",
        Enter: "DPAD_CENTER",
        Escape: "BACK",
        Backspace: "BACK",
        " ": "MEDIA_PLAY_PAUSE",
      };
      if (map[e.key]) {
        e.preventDefault();
        sendKey(map[e.key], "SHORT");
      }
    });
  }

  // ---------- Apps & Macros ----------
  function renderApps() {
    const grid = $("#apps-grid");
    grid.innerHTML = "";
    const allApps = [
      ...state.defaultApps.map((a) => ({ ...a, custom: false })),
      ...state.customApps.map((a) => ({ ...a, custom: true })),
    ];
    allApps.forEach((app) => {
      const tile = document.createElement("div");
      tile.className = app.custom ? "app-tile has-del" : "app-tile";
      tile.setAttribute("role", "button");
      tile.setAttribute("tabindex", "0");
      const iconHtml = APP_SVGS[app.id]
        ? APP_SVGS[app.id]
        : `<span>${escapeHtml(app.badge || app.name.slice(0, 2).toUpperCase())}</span>`;
      const badgeStyle = APP_SVGS[app.id] && app.id !== "settings" && app.id !== "youtube" && app.id !== "spotify"
        ? "background:rgba(255,255,255,0.14)"
        : `background:${escapeHtml(app.color || "#38bdf8")}`;
      tile.innerHTML = `
        <div class="app-badge" style="${badgeStyle}">${iconHtml}</div>
        <div class="app-title">${escapeHtml(app.name)}</div>
        ${app.custom ? '<button class="del-confirm" type="button" aria-label="Remove shortcut">Remove</button>' : ""}
      `;
      const launch = () => {
        haptic(12);
        const link = String(app.link || "");
        const isKeyShortcut = link.toLowerCase().startsWith("key:") || link === "com.android.tv.settings";
        const ok = sendWS({ type: "launch", app: link, transport: state.transport });
        if (ok && (isKeyShortcut || !(isNativeApk && state.transport === "bt"))) {
          showToast(isKeyShortcut ? `Opened ${app.name}` : `Launching ${app.name}...`);
        }
      };
      tile.addEventListener("click", (e) => {
        if (e.target.closest(".del-confirm")) return;
        launch();
      });
      tile.addEventListener("keydown", (e) => {
        if (e.key === "Enter" || e.key === " ") {
          e.preventDefault();
          launch();
        }
      });
      const del = tile.querySelector(".del-confirm");
      if (del) {
        wireTwoStepDelete(del, async () => {
          try {
            await api("/api/apps", "DELETE", { id: app.id });
            showToast(`Removed ${app.name}`);
          } catch (err) {
            showToast(err.message, "error");
          }
        });
      }
      grid.appendChild(tile);
    });
  }

  function renderMacros() {
    const list = $("#macros-list");
    list.innerHTML = "";
    state.macros.forEach((m) => {
      const item = document.createElement("div");
      item.className = "list-item";
      const summary = (m.steps || []).map((s) => `${s.action}:${s.value}`).join(" → ");
      item.innerHTML = `
        <div class="list-item-main">
          <div class="list-item-title">${escapeHtml(m.name)}</div>
          <div class="list-item-sub">${escapeHtml(summary)}</div>
        </div>
        <button class="btn-primary run-btn" type="button">Run</button>
        <button class="del-confirm" type="button" aria-label="Remove macro">Remove</button>
      `;
      item.querySelector(".run-btn").addEventListener("click", () => {
        haptic(14);
        sendWS({ type: "macro", steps: m.steps, transport: state.transport });
        showToast(`Running "${m.name}"`);
      });
      wireTwoStepDelete(item.querySelector(".del-confirm"), async () => {
        try {
          await api("/api/macros", "DELETE", { id: m.id });
          showToast(`Deleted "${m.name}"`);
        } catch (err) {
          showToast(err.message, "error");
        }
      });
      list.appendChild(item);
    });
  }

  function bindForms() {
    $("#add-app-form").addEventListener("submit", async (e) => {
      e.preventDefault();
      const name = $("#app-name").value.trim();
      const link = $("#app-link").value.trim();
      try {
        await api("/api/apps", "POST", { name, link });
        $("#app-name").value = "";
        $("#app-link").value = "";
        showToast(`Added ${name}`, "ok");
      } catch (err) {
        showToast(err.message, "error");
      }
    });

    $("#add-macro-form").addEventListener("submit", async (e) => {
      e.preventDefault();
      const name = $("#macro-name").value.trim();
      const rawSteps = $("#macro-steps").value.trim();
      const steps = [];
      rawSteps
        .split(/,(?=\s*(?:key|wait|launch|text)\s*:)/i)
        .map((s) => s.trim())
        .filter(Boolean)
        .forEach((part) => {
          const idx = part.indexOf(":");
          if (idx === -1) return;
          const kind = part.slice(0, idx).trim().toLowerCase();
          const val = part.slice(idx + 1).trim();
          if (kind === "wait") {
            const parsed = Number(val);
            const waitMs = Number.isFinite(parsed) ? Math.max(0, Math.min(10000, Math.round(parsed))) : 300;
            if (steps.length) {
              steps[steps.length - 1].delay_ms = Math.min(10000, (steps[steps.length - 1].delay_ms || 0) + waitMs);
            } else if (waitMs > 0) {
              steps.push({ action: "wait", value: `${waitMs}ms`, delay_ms: waitMs });
            }
          } else if ((kind === "key" || kind === "launch" || kind === "text") && val.length > 0) {
            steps.push({ action: kind, value: val, delay_ms: 0 });
          }
        });
      if (!steps.length) {
        showToast("Use format: key:HOME, wait:500, launch:com.google.android.youtube.tv", "error");
        return;
      }
      try {
        await api("/api/macros", "POST", { name, steps });
        $("#macro-name").value = "";
        $("#macro-steps").value = "";
        showToast(`Macro "${name}" saved`, "ok");
      } catch (err) {
        showToast(err.message, "error");
      }
    });

    $("#device-settings-form").addEventListener("submit", async (e) => {
      e.preventDefault();
      if (!state.activeHost) {
        showToast("Connect a TV first", "error");
        return;
      }
      try {
        await api("/api/device/update", "POST", {
          host: state.activeHost,
          name: $("#cfg-name").value.trim(),
          mac: $("#cfg-mac").value.trim(),
          enable_ime: $("#cfg-ime").checked,
        });
        showToast("TV settings saved", "ok");
      } catch (err) {
        showToast(err.message, "error");
      }
    });

    const triggerWol = async () => {
      try {
        const res = await api("/api/wol", "POST", {
          host: state.activeHost || undefined,
          mac: $("#cfg-mac").value.trim() || undefined,
        });
        showToast(`Wake-on-LAN sent to ${res.mac}`, "ok");
      } catch (err) {
        showToast(err.message, "error");
      }
    };
    $("#btn-wol-send").addEventListener("click", triggerWol);
    $("#btn-wol-quick").addEventListener("click", triggerWol);

    $("#btn-reconnect").addEventListener("click", async () => {
      if (!state.activeHost) {
        openModal();
        return;
      }
      try {
        await api("/api/connect", "POST", { host: state.activeHost });
        showToast("Reconnecting to TV...");
      } catch (err) {
        showToast(err.message, "error");
      }
    });

    $("#raw-key-form").addEventListener("submit", (e) => {
      e.preventDefault();
      const val = $("#raw-key-input").value.trim();
      if (!val) return;
      sendKey(val, "SHORT");
      showToast(`Sent key: ${val}`);
    });

    bindBackgroundControls();
  }

  async function saveBackground(partial) {
    const merged = { ...(state.background || {}), ...partial };
    applyBackground(merged);
    try {
      const res = await api("/api/background", "POST", partial);
      if (res.background) applyBackground(res.background);
    } catch (err) {
      showToast(err.message, "error");
    }
  }

  async function compressImageIfPossible(file) {
    if (!file || !file.type.startsWith("image/") || file.size < 450 * 1024) {
      return file;
    }
    return new Promise((resolve) => {
      const img = new Image();
      const url = URL.createObjectURL(file);
      img.onload = () => {
        URL.revokeObjectURL(url);
        const maxSide = 1440;
        let { width, height } = img;
        if (width > maxSide || height > maxSide) {
          const ratio = Math.min(maxSide / width, maxSide / height);
          width = Math.round(width * ratio);
          height = Math.round(height * ratio);
        }
        const canvas = document.createElement("canvas");
        canvas.width = width;
        canvas.height = height;
        const ctx = canvas.getContext("2d");
        ctx.drawImage(img, 0, 0, width, height);
        canvas.toBlob((blob) => resolve(blob || file), "image/jpeg", 0.86);
      };
      img.onerror = () => {
        URL.revokeObjectURL(url);
        resolve(file);
      };
      img.src = url;
    });
  }

  function bindBackgroundControls() {
    $$(".bg-preset-btn").forEach((btn) => {
      btn.addEventListener("click", () => {
        haptic(10);
        const mode = btn.dataset.bgMode;
        const preset = btn.dataset.bgPreset;
        saveBackground({ mode, preset });
      });
    });

    $("#btn-apply-gradient").addEventListener("click", () => {
      haptic(10);
      saveBackground({
        mode: "gradient",
        color1: $("#bg-color-1").value,
        color2: $("#bg-color-2").value,
      });
      showToast("Gradient background applied", "ok");
    });

    $("#bg-url-form").addEventListener("submit", (e) => {
      e.preventDefault();
      const image_url = $("#bg-url-input").value.trim();
      if (!image_url) return;
      const valid = /^(https?:\/\/[^\s"'\\<>]+|data:image\/[a-zA-Z0-9.+-]+;base64,[A-Za-z0-9+/=]+)$/.test(image_url);
      if (!valid) {
        showToast("Enter a valid https:// or http:// image URL", "error");
        return;
      }
      saveBackground({ mode: "url", image_url });
      showToast("Custom image URL set", "ok");
    });

    const fileInput = $("#bg-file-input");
    const uploadBtn = $("#btn-upload-bg");
    uploadBtn.addEventListener("click", () => {
      if (isNativeApk && window.AndroidBridge.pickBackgroundImage) {
        window.AndroidBridge.pickBackgroundImage();
        return;
      }
      fileInput.click();
    });

    fileInput.addEventListener("change", async () => {
      const rawFile = fileInput.files && fileInput.files[0];
      fileInput.value = "";
      if (!rawFile) return;
      await withLoading(uploadBtn, "Uploading...", async () => {
        try {
          const prepared = await compressImageIfPossible(rawFile);
          const fd = new FormData();
          fd.append("image", prepared, rawFile.name || "wallpaper.jpg");
          const res = await fetch("/api/background/upload", { method: "POST", body: fd });
          const data = await res.json().catch(() => ({}));
          if (!res.ok) throw new Error(data.error || "Upload failed");
          if (data.background) applyBackground(data.background);
          showToast("Custom wallpaper uploaded", "ok");
        } catch (err) {
          showToast(err.message, "error");
        }
      });
    });

    $("#btn-clear-bg").addEventListener("click", async () => {
      try {
        const frostPx = state.mtStyle === "glassy" ? 3 : state.mtStyle === "jelly" ? 11 : 8;
        if (state.background?.has_upload) {
          await api("/api/background/image", "DELETE");
        }
        await saveBackground({ mode: "ambient", image_url: "", blur: 14, dim: 24, frost: frostPx });
        showToast("Background reset to App Aura");
      } catch (err) {
        showToast(err.message, "error");
      }
    });

    const wireRange = (id, valId, key, unit) => {
      const rng = $(id);
      const valEl = $(valId);
      rng.addEventListener("input", () => {
        const v = Number(rng.value);
        valEl.textContent = `${v}${unit}`;
        state.background = { ...(state.background || {}), [key]: v };
        applyBackgroundVars(state.background);
      });
      rng.addEventListener("change", () => {
        saveBackground({ [key]: Number(rng.value) });
      });
    };
    wireRange("#rng-bg-blur", "#val-bg-blur", "blur", "px");
    wireRange("#rng-bg-dim", "#val-bg-dim", "dim", "%");
    wireRange("#rng-frost", "#val-frost", "frost", "px");

    $$("#mt-style-seg .seg-btn").forEach((btn) => {
      btn.addEventListener("click", () => {
        haptic(12);
        applyGlassStyle(btn.dataset.mtStyle, state.mtBloom, true);
      });
    });
    $$("#mt-bloom-seg .seg-btn").forEach((btn) => {
      btn.addEventListener("click", () => {
        haptic(10);
        applyGlassStyle(state.mtStyle, btn.dataset.mtBloom, false);
      });
    });
  }

  // ---------- Device Discovery & Pairing Modal ----------
  function isHostPaired(host, rawPaired = false) {
    if (rawPaired) return true;
    const h = String(host || "").trim();
    if (!h) return false;
    if ((state.devices || []).some((d) => String(d.host || "").trim() === h && d.paired === true)) {
      return true;
    }
    if (state.tv && String(state.tv.host || "").trim() === h && state.tv.status === "connected") {
      return true;
    }
    return false;
  }

  let pairEpoch = 0;

  function hidePinBox(cancelRemote = false) {
    pairEpoch++;
    const pinBox = $("#pin-box");
    const hadPending = Boolean(state.pendingPairHost || (pinBox && !pinBox.classList.contains("hidden")));
    state.pendingPairHost = "";
    if (pinBox) pinBox.classList.add("hidden");
    const pinInput = $("#pair-pin-input");
    if (pinInput) pinInput.value = "";
    if (cancelRemote && hadPending) {
      api("/api/pair/cancel", "POST", {}).catch(() => {});
    }
  }

  function refreshBtDevices() {
    if (!isNativeApk) return;
    api("/api/bt/devices", "GET").then((r) => {
      if (r.bt) {
        state.bt = r.bt;
        renderBluetoothDevices();
      }
    }).catch(() => {});
  }

  function setModalPane(pane, animateSlider = false) {
    const tr = pane === "bt" ? "bt" : "wifi";
    $$("#transport-switcher .seg-btn").forEach((b) => {
      const active = (b.dataset.transport || "wifi") === tr;
      b.classList.toggle("active", active);
      b.setAttribute("aria-selected", active ? "true" : "false");
    });
    $("#modal-wifi-pane")?.classList.toggle("hidden", tr !== "wifi");
    $("#modal-bt-pane")?.classList.toggle("hidden", tr !== "bt");
    syncSlider($("#transport-switcher"), ".pill-slider", $("#transport-switcher .seg-btn.active"), animateSlider);
    if (tr === "bt") {
      refreshBtDevices();
    }
  }

  function openModal(initialPane = null) {
    $("#device-modal").classList.remove("hidden");
    if (!state.pendingPairHost) {
      hidePinBox(false);
    }
    renderSavedDevices();
    renderDiscoveredDevices();
    const tr = (typeof initialPane === "string" ? initialPane : null) || state.transport || "wifi";
    setModalPane(tr, false);
    requestAnimationFrame(() => {
      syncSlider($("#transport-switcher"), ".pill-slider", $("#transport-switcher .seg-btn.active"), false);
    });
  }

  function closeModal() {
    $("#device-modal").classList.add("hidden");
    hidePinBox(true);
  }

  window.__handleBack = () => {
    const modal = $("#device-modal");
    if (modal && !modal.classList.contains("hidden")) {
      closeModal();
      return true;
    }
    const activeTab = $(".tabbar .tab-btn.active");
    if (activeTab && activeTab.dataset.tab !== "remote") {
      switchToTab("remote");
      return true;
    }
    return false;
  };

  function renderSavedDevices() {
    const list = $("#saved-devices-list");
    list.innerHTML = "";
    if (!state.devices.length) {
      list.innerHTML = `<div class="muted-note">No paired TVs yet. Run a Quick Scan or enter your TV's IP address below.</div>`;
      return;
    }
    state.devices.forEach((dev) => {
      const isCurrent = dev.host === state.activeHost;
      const paired = isHostPaired(dev.host, dev.paired === true);
      const isConnected = isCurrent && state.tv && state.tv.status === "connected";
      const tlsRejected = isCurrent && state.tv && state.tv.status === "error";
      const statusText = isConnected ? "Connected" : (isCurrent ? "Active" : "");
      const pairBadge = paired ? "Paired" : "Not paired";
      const showRepair = !paired || tlsRejected;
      const item = document.createElement("div");
      item.className = "list-item";
      item.innerHTML = `
        <div class="list-item-main">
          <div class="list-item-title">${escapeHtml(dev.name || dev.host)}${statusText ? " · " + statusText : ""}</div>
          <div class="list-item-sub">${escapeHtml(dev.host)} · ${pairBadge}${dev.mac ? " · " + escapeHtml(dev.mac) : ""}</div>
        </div>
        ${showRepair ? `<button class="btn-primary repair-btn" type="button">${tlsRejected ? "Re-pair" : "Pair"}</button>` : ""}
        <button class="btn-secondary use-btn" type="button">${isCurrent ? (isConnected ? "Reconnect" : "Retry") : "Connect"}</button>
        <button class="del-confirm" type="button" aria-label="Forget TV">Remove</button>
      `;
      const repairBtn = item.querySelector(".repair-btn");
      if (repairBtn) {
        repairBtn.addEventListener("click", async () => {
          $("#pair-host-input").value = dev.host;
          await startPairing(dev.host, repairBtn);
        });
      }
      item.querySelector(".use-btn").addEventListener("click", async () => {
        try {
          hidePinBox(true);
          await api("/api/connect", "POST", { host: dev.host });
          showToast(`Connecting to ${dev.name || dev.host}...`);
          closeModal();
        } catch (err) {
          showToast(err.message, "error");
        }
      });
      wireTwoStepDelete(item.querySelector(".del-confirm"), async () => {
        try {
          if (state.pendingPairHost === dev.host) hidePinBox(true);
          await api("/api/device/delete", "POST", { host: dev.host });
          showToast(`Removed ${dev.name || dev.host}`);
        } catch (err) {
          showToast(err.message, "error");
        }
      });
      list.appendChild(item);
    });
  }

  function renderDiscoveredDevices() {
    const container = $("#discovered-list");
    if (!container || !state.hasScanned) return;
    const found = state.discoveredDevices || [];
    container.innerHTML = "";
    if (!found.length) {
      container.innerHTML = `<div class="muted-note">No TVs found automatically. Try Deep Subnet Scan or enter the TV IP manually below (TV Settings → Network &amp; Internet → IP address).</div>`;
      return;
    }
    found.forEach((tv) => {
      const paired = isHostPaired(tv.host, tv.paired === true);
      const isConnected = state.tv && String(state.tv.host || "").trim() === String(tv.host || "").trim() && state.tv.status === "connected";
      const item = document.createElement("div");
      item.className = "list-item";
      item.innerHTML = `
        <div class="list-item-main">
          <div class="list-item-title">${escapeHtml(tv.name)}</div>
          <div class="list-item-sub">${escapeHtml(tv.host)} · ${escapeHtml(tv.source)}${isConnected ? " · Connected" : (paired ? " · Paired" : "")}</div>
        </div>
        <button class="${paired ? "btn-secondary" : "btn-primary"} act-btn" type="button">${isConnected ? "Connected" : (paired ? "Connect" : "Pair")}</button>
      `;
      item.querySelector(".act-btn").addEventListener("click", async (e) => {
        const actBtn = e.currentTarget;
        if (paired) {
          try {
            await withLoading(actBtn, "Connecting...", async () => {
              hidePinBox(true);
              await api("/api/connect", "POST", { host: tv.host });
              showToast(`Connecting to ${tv.name || tv.host}...`);
              closeModal();
            });
          } catch (err) {
            showToast(err.message, "error");
          }
        } else {
          $("#pair-host-input").value = tv.host;
          await startPairing(tv.host, actBtn);
        }
      });
      container.appendChild(item);
    });
  }

  async function scanTVs(deepScan, btn) {
    const container = $("#discovered-list");
    hidePinBox(true);
    container.innerHTML = `<div class="muted-note">${deepScan ? "Scanning local /24 subnet for Android TVs..." : "Searching Wi-Fi (mDNS) for Android TVs..."}</div>`;
    await withLoading(btn, deepScan ? "Scanning..." : "Searching...", async () => {
      try {
        const res = await api(`/api/discover?scan=${deepScan ? "1" : "0"}`);
        state.hasScanned = true;
        state.discoveredDevices = res.devices || [];
        renderDiscoveredDevices();
      } catch (err) {
        container.innerHTML = `<div class="muted-note">${escapeHtml(err.message)}</div>`;
      }
    });
  }

  async function startPairing(host, btn) {
    const cleanHost = String(host || "").trim();
    if (!cleanHost) return;
    if (state.pendingPairHost && state.pendingPairHost !== cleanHost) {
      hidePinBox(true);
    }
    const myEpoch = ++pairEpoch;
    await withLoading(btn, "Pairing...", async () => {
      try {
        showToast(`Connecting to ${cleanHost} for pairing...`);
        const res = await api("/api/pair/start", "POST", { host: cleanHost });
        const modal = $("#device-modal");
        if (myEpoch !== pairEpoch || !modal || modal.classList.contains("hidden")) {
          api("/api/pair/cancel", "POST", {}).catch(() => {});
          return;
        }
        state.pendingPairHost = cleanHost;
        $("#pin-box").classList.remove("hidden");
        $("#pin-prompt-label").textContent = `Enter the 6-character code shown on ${res.tv?.name || cleanHost}:`;
        const pinInput = $("#pair-pin-input");
        pinInput.value = "";
        pinInput.focus();
      } catch (err) {
        if (myEpoch === pairEpoch) showToast(err.message, "error");
      }
    });
  }

  function renderBluetoothDevices() {
    const list = $("#bt-devices-list");
    if (!list) return;
    list.innerHTML = "";
    const devs = (state.bt && state.bt.devices) || [];
    if (state.bt && state.bt.permitted && state.bt.enabled === false) {
      list.innerHTML = `<div class="muted-note">Bluetooth is turned off on this device. Turn on Bluetooth first, then tap Refresh Paired.</div>`;
      return;
    }
    if (!devs.length) {
      list.innerHTML = `<div class="muted-note">No paired Bluetooth devices found. Tap "Make Discoverable", pair your phone in TV Bluetooth settings, then tap Refresh Paired.</div>`;
      return;
    }
    devs.forEach((dev) => {
      const isConn = state.bt.connected && state.bt.deviceAddress === dev.address;
      const item = document.createElement("div");
      item.className = "list-item";
      item.innerHTML = `
        <div class="list-item-main">
          <div class="list-item-title">${escapeHtml(dev.name || dev.address)}</div>
          <div class="list-item-sub">${escapeHtml(dev.address)}${isConn ? " · Connected" : ""}</div>
        </div>
        <button class="btn-primary bt-conn-btn" type="button">${isConn ? "Disconnect" : "Connect"}</button>
      `;
      item.querySelector(".bt-conn-btn").addEventListener("click", async (e) => {
        const btn = e.currentTarget;
        await withLoading(btn, isConn ? "Disconnecting..." : "Connecting...", async () => {
          try {
            if (isConn) {
              await api("/api/bt/disconnect", "POST", {});
            } else {
              await api("/api/bt/connect", "POST", { address: dev.address });
              state.transport = "bt";
              renderStatus();
              closeModal();
            }
          } catch (err) {
            showToast(err.message, "error");
          }
        });
      });
      list.appendChild(item);
    });
  }

  function bindModal() {
    $("#device-pill").addEventListener("click", () => openModal());
    $("#btn-bt-quick")?.addEventListener("click", () => openModal("bt"));
    $("#close-modal").addEventListener("click", closeModal);
    $(".modal-backdrop").addEventListener("click", closeModal);

    $$("#transport-switcher .seg-btn").forEach((btn) => {
      btn.addEventListener("click", () => {
        const tr = btn.dataset.transport || "wifi";
        setModalPane(tr, true);
        if (tr === "wifi" || state.bt?.connected) {
          state.transport = tr;
          if (isNativeApk) {
            api("/api/transport", "POST", { transport: tr }).catch(() => {});
          }
          renderStatus();
        }
      });
    });

    $("#btn-bt-discoverable")?.addEventListener("click", () => {
      if (isNativeApk) api("/api/bt/discoverable", "POST", {}).catch((e) => showToast(e.message, "error"));
    });
    $("#btn-bt-refresh")?.addEventListener("click", () => {
      if (isNativeApk) {
        api("/api/bt/devices", "GET").then((r) => {
          if (r.bt) { state.bt = r.bt; renderBluetoothDevices(); }
        }).catch((e) => showToast(e.message, "error"));
      }
    });

    // IR Blaster controls
    $$("#ir-brand-group .seg-btn").forEach((btn) => {
      btn.addEventListener("click", () => {
        const brand = btn.dataset.irBrand || "samsung";
        state.ir.brand = brand;
        localStorage.setItem("mt_ir_brand", brand);
        $$("#ir-brand-group .seg-btn").forEach((b) => {
          const active = b === btn;
          b.classList.toggle("active", active);
          b.setAttribute("aria-selected", active ? "true" : "false");
        });
        syncSlider($("#ir-brand-group"), ".pill-slider", btn, true);
        if (isNativeApk) {
          api("/api/ir", "POST", { brand }).catch(() => {});
        }
      });
    });
    $$("[data-ir-cmd]").forEach((btn) => {
      btn.addEventListener("click", () => {
        haptic(12);
        if (isNativeApk && window.AndroidBridge.sendIr) {
          window.AndroidBridge.sendIr(state.ir.brand, btn.dataset.irCmd);
        }
      });
    });

    $("#btn-scan-mdns").addEventListener("click", (e) => scanTVs(false, e.currentTarget));
    $("#btn-scan-deep").addEventListener("click", (e) => scanTVs(true, e.currentTarget));

    const pairForm = $("#pair-finish-form");
    if (pairForm && !$("#btn-pair-cancel")) {
      const cancelBtn = document.createElement("button");
      cancelBtn.id = "btn-pair-cancel";
      cancelBtn.type = "button";
      cancelBtn.className = "btn-secondary";
      cancelBtn.textContent = "Cancel";
      cancelBtn.addEventListener("click", () => hidePinBox(true));
      pairForm.appendChild(cancelBtn);
    }

    $("#pair-pin-input")?.addEventListener("input", (e) => {
      const clean = e.target.value.replace(/[^0-9a-fA-F]/g, "").toUpperCase().slice(0, 6);
      if (e.target.value !== clean) e.target.value = clean;
    });

    $("#pair-start-form").addEventListener("submit", async (e) => {
      e.preventDefault();
      const host = $("#pair-host-input").value.trim();
      if (host) await startPairing(host, $("#btn-pair-start"));
    });

    pairForm.addEventListener("submit", async (e) => {
      e.preventDefault();
      const pinInput = $("#pair-pin-input");
      const pin = pinInput.value.replace(/[^0-9a-fA-F]/g, "").toUpperCase();
      pinInput.value = pin;
      if (pin.length !== 6) {
        showToast("Enter the 6-character hex code shown on your TV", "error");
        pinInput.focus();
        return;
      }
      await withLoading($("#btn-pair-finish"), "Verifying...", async () => {
        try {
          const res = await api("/api/pair/finish", "POST", { pin });
          const pairedDev = res.device;
          if (pairedDev && pairedDev.host) {
            const idx = (state.devices || []).findIndex((d) => d.host === pairedDev.host);
            if (idx >= 0) state.devices[idx] = pairedDev;
            else state.devices.push(pairedDev);
            (state.discoveredDevices || []).forEach((d) => {
              if (d.host === pairedDev.host) d.paired = true;
            });
          }
          hidePinBox(false);
          renderSavedDevices();
          renderDiscoveredDevices();
          showToast(`Paired with ${pairedDev?.name || "TV"}!`, "ok");
          closeModal();
        } catch (err) {
          showToast(err.message, "error");
          if (/No active pairing session/i.test(err.message || "")) {
            hidePinBox(false);
          } else {
            pinInput.focus();
            pinInput.select();
          }
        }
      });
    });
  }

  function escapeHtml(str) {
    return String(str || "").replace(/[&<>"']/g, (c) => ({
      "&": "&amp;",
      "<": "&lt;",
      ">": "&gt;",
      '"': "&quot;",
      "'": "&#39;",
    }[c]));
  }

  // Clean up any stale service worker from prior localhost apps
  if ("serviceWorker" in navigator) {
    navigator.serviceWorker.getRegistrations().then((regs) => {
      regs.forEach((r) => r.unregister());
    }).catch(() => {});
  }

  // Init
  initGlassGrain();
  bindTabs();
  bindKeyButtons();
  bindTouchpad();
  bindKeyboardPanel();
  bindForms();
  bindModal();
  upgradeGlassSwitches();
  upgradeGlassSliders();
  bindGlassPress();
  applyGlassStyle(state.mtStyle, state.mtBloom, false);
  applyIrBrand(state.ir.brand);
  syncAllSliders(false);
  window.addEventListener("resize", () => {
    syncAllSliders(false);
    $$(".ios-range").forEach((el) => el._syncMtSlider?.());
  });
  if (typeof ResizeObserver !== "undefined") {
    const ro = new ResizeObserver(() => syncAllSliders(false));
    const tb = $(".tabbar");
    if (tb) ro.observe(tb);
  }
  connectWS();
})();

// Museng Switcher bridge — injected only on muse.ai origins.
// Token is substituted by the native side; pages that do not know it
// cannot use the JS interface.
(function () {
  'use strict';
  var TOKEN = '__MUSENG_TOKEN__';
  // H4: the token lives only in this closure. The global is a boolean
  // marker so page scripts cannot read the token back out.
  if (window.__musengBridgeInstalled) return;
  window.__musengBridgeInstalled = true;

  // Scroll Web tidak nyangkut (v1.1.1): gestur vertikal milik
  // halaman, sheet/dialog maks 85dvh agar tidak mengunci
  // viewport. Hanya muse.ai (bridge tidak diinjeksi di
  // origin lain), idempoten, tanpa menyentuh overflow modal.
  function installScrollFix() {
    try {
      if (!document.documentElement) return false;
      if (document.getElementById('museng-scroll-fix')) return true;
      var style = document.createElement('style');
      style.id = 'museng-scroll-fix';
      style.textContent =
        'html,body{touch-action:pan-y pinch-zoom;-webkit-tap-highlight-color:transparent;}' +
        '[role="dialog"],[aria-modal="true"]' +
        '{max-height:85dvh;}';
      (document.head || document.documentElement).appendChild(style);
      return true;
    } catch (e) { return false; }
  }
  if (!installScrollFix()
      && document.addEventListener) {
    document.addEventListener('DOMContentLoaded', installScrollFix);
  }

  var lastActionAt = 0;
  var lastStateHash = '';
  var blockedHashes = {};
  var choiceHashes = {};
  var continueStreak = 0;
  var retryStreak = 0;
  var lastRetryAt = 0;
  var lastContinueAt = 0;
  var lastUrl = '';
  var lastPruneAt = 0;
  var scanTimer = null;
  var scanTimerAt = 0;
  var heartbeatTimer = null;
  // Parked = akun tidak terlihat yang diparkir native
  // (config.parked). Scan hemat: heartbeat 15 dtk, observer
  // debounce 1 dtk. Jalur terlihat tetap observer 350 ms + loop
  // 1,5 dtk; hidden non-parked tetap 6 dtk seperti sebelumnya.
  // Parked menang atas hidden.
  var parkedMode = false;
  var PARKED_HEARTBEAT_MS = 15000;
  var PARKED_OBSERVER_MS = 1000;
  var HIDDEN_LOOP_MS = 6000;
  var HIDDEN_OBSERVER_MS = 6000;
  var VISIBLE_LOOP_MS = 1500;
  var VISIBLE_OBSERVER_MS = 350;
  function loopDelayMs(parked, hidden) {
    if (parked) return PARKED_HEARTBEAT_MS;
    return hidden ? HIDDEN_LOOP_MS : VISIBLE_LOOP_MS;
  }
  function observerDelayMs(parked, hidden) {
    if (parked) return PARKED_OBSERVER_MS;
    return hidden ? HIDDEN_OBSERVER_MS : VISIBLE_OBSERVER_MS;
  }
  // Set by the native side while a 2-account discussion runs: the
  // other account's reply is untrusted input, so auto-approve /
  // auto-choice / auto-continue / auto-retry must not act on it.
  var automationPaused = false;
  // S3: the native interface is captured once into this closure.
  // Page script replacing window.MusengBridge afterwards cannot
  // redirect bridge traffic, and every __museng* entry point the
  // native side calls requires the token as first argument, so a
  // page script that merely knows the function names cannot drive
  // fill/send/download itself.
  var nativeBridge = null;
  function native() {
    if (!nativeBridge) nativeBridge = window.MusengBridge || null;
    return nativeBridge;
  }
  function tokenOk(t) { return t === TOKEN; }
  window.__musengSetAutomationPaused = function (t, v) {
    if (!tokenOk(t)) return 'UNAUTHORIZED';
    automationPaused = !!v;
    return automationPaused ? 'PAUSED' : 'ACTIVE';
  };

  function post(type, data) {
    try {
      var nb = native();
      if (nb && nb.postMessage) {
        nb.postMessage(TOKEN, JSON.stringify({ type: type, data: data || {} }));
      }
    } catch (e) { /* native side gone */ }
  }

  function getConfig() {
    try {
      var nb = native();
      if (nb && nb.getConfig) {
        var cfg = JSON.parse(nb.getConfig(TOKEN) || '{}');
        var parked = !!cfg.parked;
        if (parked !== parkedMode) {
          parkedMode = parked;
          // Transisi parked<->terlihat langsung mengatur ulang
          // heartbeat yang sedang menunggu, tidak menunggu timer
          // lama (mis. 15 dtk) habis dulu.
          if (heartbeatTimer !== null) scheduleHeartbeat();
        }
        return cfg;
      }
    } catch (e) { /* fall through */ }
    return { autoApprove: false, mode: 'once', guardSensitive: true,
             autoChoice: 'off', autoContinue: false, autoRetry: false,
             parked: false };
  }

  function normalize(s) {
    return String(s || '')
      .toLowerCase()
      .replace(/[\u2018\u2019]/g, "'")
      .replace(/[^a-z0-9$%+.,:/\s-]/g, ' ')
      .replace(/\s+/g, ' ')
      .trim();
  }

  function labelOf(el) {
    var parts = [];
    try { parts.push(el.innerText || el.textContent || ''); } catch (e) {}
    try {
      parts.push(el.getAttribute('aria-label') || '');
      parts.push(el.getAttribute('title') || '');
      if (el.tagName === 'INPUT') parts.push(el.value || '');
    } catch (e) {}
    return normalize(parts.join(' '));
  }

  function isVisible(el) {
    try {
      if (!el || el.disabled) return false;
      if (el.getAttribute && el.getAttribute('aria-disabled') === 'true') return false;
      var r = el.getBoundingClientRect();
      if (!r || r.width < 4 || r.height < 4) return false;
      var st = window.getComputedStyle(el);
      if (!st || st.display === 'none' || st.visibility === 'hidden' || Number(st.opacity) === 0) return false;
      return true;
    } catch (e) { return false; }
  }

  function ancestorText(el, levels) {
    var node = el;
    var best = '';
    for (var i = 0; i < levels && node; i++) {
      node = node.parentElement;
      if (!node) break;
      var t = normalize(node.innerText || node.textContent || '');
      if (t.length > best.length && t.length < 2400) best = t;
      var role = node.getAttribute && node.getAttribute('role');
      if (role === 'dialog' || role === 'alertdialog' || node.tagName === 'DIALOG') {
        return normalize(node.innerText || node.textContent || '');
      }
    }
    return best;
  }

  // S2: only specific approval-card wording counts as context.
  // Generic words (tool, akses, allow, izin alone, the button's own
  // label) made contextOk tautological: any button near chat text
  // mentioning them passed.
  var APPROVAL_CUES = [
    'persetujuan', 'perizinan', 'permission request', 'approval request',
    'meminta akses', 'minta akses', 'requesting access', 'wants to access',
    'ingin mengakses', 'memerlukan persetujuan', 'needs your approval',
    'requires approval', 'permintaan izin', 'muse ingin', 'muse wants',
    'ingin menggunakan', 'wants to use', 'tool call', 'panggilan alat',
    'meminta izin', 'asking for permission', 'izin diperlukan',
    'permission required', 'setujui permintaan', 'approve this request',
    'perlu ditinjau', 'needs review', 'review required',
    'tinjau permintaan ini', 'review this request'
  ];

  var SENSITIVE_CUES = [
    'pembayaran', 'bayar', 'payment', 'pay now', 'checkout',
    'purchase', 'membeli', 'beli sekarang', 'buy now', 'total harga',
    'total price', 'kartu kredit', 'credit card', 'transfer',
    'send money', 'kirim uang', 'kirim email', 'send email',
    'hapus', 'delete', 'remove all', 'reset akun', 'format',
    'kata sandi', 'password', 'kode verifikasi', 'verification code',
    'kode otp', 'one-time code', 'bagikan lokasi', 'share location',
    'share your location', 'lokasi presisi', 'precise location',
    'bagikan file', 'share file', 'jalankan perintah', 'run command',
    'eksekusi perintah', 'install aplikasi', 'pasang aplikasi',
    'install app', 'unduh file', 'download file', 'cabut akses',
    'revoke access', 'ubah kata sandi', 'change password',
    'nonaktifkan akun', 'deactivate', 'tutup akun', 'close account',
    'merge', 'git push', 'push ke', 'publish', 'terbitkan', 'posting',
    'postingan', 'post to', 'upload', 'unggah', 'deploy'
  ];

  function containsAny(text, cues) {
    for (var i = 0; i < cues.length; i++) {
      if (text.indexOf(cues[i]) >= 0) return cues[i];
    }
    return null;
  }

  // Classify a clickable label. Returns one of:
  // 'always' | 'once' | 'review' | 'confirm' | 'deny' | null
  function classify(label) {
    if (!label || label.length > 80) return null;
    var l = ' ' + label + ' ';
    if (l.indexOf(' always allow ') >= 0 || l.indexOf(' selalu izinkan ') >= 0 ||
        l.indexOf(' allow always ') >= 0 || l.indexOf(' izinkan selalu ') >= 0 ||
        label === 'always' || label === 'selalu') return 'always';
    if (l.indexOf(' allow once ') >= 0 || l.indexOf(' izinkan sekali ') >= 0 ||
        l.indexOf(' approve once ') >= 0 || l.indexOf(' setujui sekali ') >= 0 ||
        l.indexOf(' izinkan satu kali ') >= 0 || l.indexOf(' allow one time ') >= 0) return 'once';
    if (label === 'allow' || label === 'izinkan' || label === 'approve' ||
        label === 'setujui' || label === 'ya izinkan' || label === 'yes allow' ||
        label === 'berikan izin' || label === 'grant') return 'once-generic';
    if (label === 'tinjau' || label === 'review' ||
        l.indexOf(' tinjau permintaan ') >= 0 || l.indexOf(' review request ') >= 0 ||
        l.indexOf(' tinjau izin ') >= 0 || l.indexOf(' review permission ') >= 0) return 'review';
    // Penolakan dicek sebelum label final: tidak pernah diklik.
    if (label === 'deny' || label === 'tolak' || label === 'decline' ||
        label === 'jangan izinkan' || label === 'do not allow' ||
        label === 'jangan gunakan' || label === 'jangan pakai' ||
        label === "don't use" || label === 'do not use' ||
        label === 'batal' || label === 'cancel' ||
        label === 'tidak' || label === 'no') return 'deny';
    if (label === 'konfirmasi' || label === 'confirm' || label === 'lanjutkan' ||
        label === 'continue' || label === 'selesai' || label === 'done') return 'confirm';
    // Label final kartu izin (bukti HP Aja v4.3.0: kartu
    // "Perlu ditinjau: Gunakan browser yang sudah masuk…"
    // dengan tombol Gunakan browser / Jangan gunakan).
    // Hanya diklik dalam konteks kartu kuat (tryAutoApprove).
    if (label === 'gunakan browser' || label === 'use browser' ||
        label === 'gunakan' || label === 'pakai' || label === 'use' ||
        label === 'ya' || label === 'yes' || label === 'ok' ||
        label === 'oke') return 'final';
    return null;
  }

  // H2: approval controls are buttons, never links. Chat content
  // (message bodies, markdown) is never an approval card.
  function inChatContent(el) {
    var node = el;
    for (var i = 0; i < 12 && node; i++) {
      if (node.getAttribute) {
        if (node.getAttribute('data-message-author-role')) return true;
        var cls = String(node.className || '');
        if (cls.indexOf('markdown') >= 0) return true;
      }
      if (node.tagName === 'ARTICLE') return true;
      node = node.parentElement;
    }
    return false;
  }

  function clickables() {
    var sel = 'button, [role="button"], [role="radio"], [role="option"], ' +
              '[role="menuitem"], [role="menuitemradio"], input[type="button"], ' +
              'input[type="submit"]';
    var nodes = document.querySelectorAll(sel);
    var out = [];
    for (var i = 0; i < nodes.length; i++) {
      var el = nodes[i];
      if (!isVisible(el)) continue;
      if (inChatContent(el)) continue;
      var label = labelOf(el);
      var kind = classify(label);
      if (!kind) continue;
      out.push({ el: el, label: label, kind: kind });
    }
    return out;
  }

  function recentlyClicked(el, windowMs) {
    var t = Number(el.getAttribute('data-museng-clicked') || 0);
    return t > 0 && (Date.now() - t) < windowMs;
  }

  function doClick(item, action) {
    var el = item.el;
    try { el.setAttribute('data-museng-clicked', String(Date.now())); } catch (e) {}
    lastActionAt = Date.now();
    try { el.focus(); } catch (e) {}
    try {
      var opts = { bubbles: true, cancelable: true, view: window };
      el.dispatchEvent(new PointerEvent('pointerdown', opts));
      el.dispatchEvent(new MouseEvent('mousedown', opts));
      el.dispatchEvent(new PointerEvent('pointerup', opts));
      el.dispatchEvent(new MouseEvent('mouseup', opts));
    } catch (e) { /* PointerEvent may not exist everywhere */ }
    el.click();
    post(action, { label: item.label, kind: item.kind });
  }

  // Two buttons belong to the same approval card only when their
  // common ancestor is close (a few levels up, not <main>/<body>)
  // and small (card-sized text, not the whole page).
  function sameApprovalCard(a, b) {
    var ancestors = [];
    var node = a;
    for (var i = 0; i < 5 && node; i++) {
      ancestors.push(node);
      node = node.parentElement;
    }
    node = b;
    for (var j = 0; j < 5 && node; j++) {
      var idx = ancestors.indexOf(node);
      if (idx >= 0) {
        if (idx + j > 6) return false;
        var text = normalize(node.innerText || node.textContent || '');
        return text.length < 2000;
      }
      node = node.parentElement;
    }
    return false;
  }

  // Returns 'approved' | 'review' | 'sensitive' | 'none' so the
  // native approve-all sweep (v4.2.0) can tell what happened
  // instead of guessing from the pending flag alone.
  function tryAutoApprove(cfg) {
    if (Date.now() - lastActionAt < 1200) return 'none';
    var items = clickables();
    if (!items.length) return 'none';
    var sawSensitive = false;

    function contextOk(item) {
      // Per-card context (M4/S2): a Deny/Tolak button somewhere on
      // the page is not enough — it must share a container with
      // this button. Otherwise specific approval wording must be
      // present in the surrounding text with the button's own
      // label removed, so the label cannot vouch for itself.
      for (var d = 0; d < items.length; d++) {
        if (items[d].kind === 'deny'
            && sameApprovalCard(item.el, items[d].el)) return true;
      }
      var ctx = ancestorText(item.el, 7);
      if (item.label) ctx = ctx.split(item.label).join(' ');
      return !!containsAny(ctx, APPROVAL_CUES);
    }

    function sensitiveHit(item) {
      if (!cfg.guardSensitive) return null;
      var ctx = ancestorText(item.el, 8);
      return containsAny(ctx, SENSITIVE_CUES);
    }

    function reportBlocked(item, cue) {
      var hash = item.label + '|' + cue;
      if (blockedHashes[hash]) return;
      if (Object.keys(blockedHashes).length > 100) blockedHashes = {};
      blockedHashes[hash] = Date.now();
      post('auto_blocked_sensitive', { label: item.label, cue: cue });
    }

    // 1) Direct allow buttons, in the order the user configured.
    var order = cfg.mode === 'always'
      ? ['always', 'once', 'once-generic']
      : ['once', 'once-generic']; // mode 'once' never clicks "always"
    for (var o = 0; o < order.length; o++) {
      for (var i = 0; i < items.length; i++) {
        var item = items[i];
        if (item.kind !== order[o]) continue;
        if (recentlyClicked(item.el, 6000)) continue;
        if (!contextOk(item)) continue;
        var cue = sensitiveHit(item);
        if (cue) { sawSensitive = true; reportBlocked(item, cue); continue; }
        // Radio/option style choices need a following confirm click;
        // remember that so the next scan can finish the job.
        var role = item.el.getAttribute && item.el.getAttribute('role');
        doClick(item, 'auto_approved');
        if (role === 'radio' || role === 'option' || role === 'menuitemradio') {
          window.__musengAwaitConfirm = Date.now();
          scheduleScan(500);
          scheduleScan(1100);
        }
        return 'approved';
      }
    }

    // 2) A previously chosen radio option may now need Confirm/Setujui.
    if (window.__musengAwaitConfirm &&
        Date.now() - window.__musengAwaitConfirm < 8000) {
      for (var c = 0; c < items.length; c++) {
        var ci = items[c];
        if (ci.kind !== 'confirm' && ci.kind !== 'once-generic') continue;
        if (recentlyClicked(ci.el, 6000)) continue;
        if (!contextOk(ci)) continue;
        var cue2 = sensitiveHit(ci);
        if (cue2) { sawSensitive = true; reportBlocked(ci, cue2); continue; }
        window.__musengAwaitConfirm = 0;
        doClick(ci, 'auto_approved');
        return 'approved';
      }
    }

    // 2b) Label final (Gunakan browser/Ya/OK/…) hanya dalam
    // konteks kartu kuat: tombol penolakan sekartu ATAU penanda
    // kartu eksplisit (Perlu ditinjau/meminta izin/…) di teks
    // sekitar tanpa label tombol itu sendiri. Di luar kartu,
    // Ya/OK biasa tidak pernah diklik.
    function strongCardContext(item) {
      for (var d = 0; d < items.length; d++) {
        if (items[d].kind === 'deny'
            && sameApprovalCard(item.el, items[d].el)) return true;
      }
      var ctx = ancestorText(item.el, 7);
      if (item.label) ctx = ctx.split(item.label).join(' ');
      return !!containsAny(ctx, APPROVAL_CUES);
    }
    for (var f = 0; f < items.length; f++) {
      var fi = items[f];
      if (fi.kind !== 'final' && fi.kind !== 'confirm') continue;
      if (recentlyClicked(fi.el, 6000)) continue;
      if (!strongCardContext(fi)) continue;
      var cueF = sensitiveHit(fi);
      if (cueF) { sawSensitive = true; reportBlocked(fi, cueF); continue; }
      doClick(fi, 'auto_approved');
      return 'approved';
    }

    // 3) No allow button yet: open the approval card via Tinjau/Review.
    for (var r = 0; r < items.length; r++) {
      var ri = items[r];
      if (ri.kind !== 'review') continue;
      if (recentlyClicked(ri.el, 5000)) continue;
      if (!contextOk(ri)) continue;
      var cue3 = sensitiveHit(ri);
      if (cue3) { sawSensitive = true; reportBlocked(ri, cue3); continue; }
      doClick(ri, 'auto_review_clicked');
      // The sheet animates in; rescan a few times to catch its buttons.
      scheduleScan(450);
      scheduleScan(1000);
      scheduleScan(1800);
      return 'review';
    }
    return sawSensitive ? 'sensitive' : 'none';
  }

  // One explicit approval attempt for the native approve-all
  // sweep: the user tapped "Setujui semua izin" once, so this
  // runs even when per-account auto-approve is off. Mode
  // (once/always) and the sensitive guard still follow the
  // account's stored config; a discussion pause still wins.
  window.__musengApproveOnce = function (t) {
    if (!tokenOk(t)) return 'UNAUTHORIZED';
    try {
      if (automationPaused) return 'paused';
      if (!hasPendingApproval()) return 'none';
      return tryAutoApprove(getConfig());
    } catch (e) {
      return 'none';
    }
  };

  // ---- Auto-choice: pick the option that continues progress ----
  var PROCEED_CUES = [
    'kerjakan', 'lanjutkan', 'lanjut', 'setuju', 'sudah sesuai', 'sesuai',
    'proceed', 'continue', 'go ahead', 'benar', 'betul', 'mulai sekarang',
    'buat sekarang', 'push', 'merge', 'terapkan', 'jalankan', 'eksekusi',
    'pilih ini', 'gunakan ini', 'pakai ini', 'kirim sekarang',
    'perbaiki sekarang', 'update sekarang', 'pasang sekarang',
    'aktifkan', 'nyalakan', 'ya', 'yes', 'oke', 'ok', 'gas', 'buat',
    'simpan', 'buka sekarang', 'setujui', 'izinkan'
  ];
  var DEFER_CUES = [
    'ubah', 'tunggu', 'nanti', 'dulu', 'batal', 'cancel', 'jangan',
    'tidak usah', 'tidak', 'stop', 'berhenti', 'pikir', 'cek dulu',
    'lihat dulu', 'tanya', 'skip', 'lewati', 'abaikan', 'belum',
    'ragu', 'manual', 'tes dulu', 'no'
  ];
  // M5: same sensitive vocabulary as auto-approve, applied to every
  // option label (and, in tryAutoChoice, the surrounding context).
  var CHOICE_SENSITIVE = SENSITIVE_CUES;

  function containsCue(label, cue) {
    // Whole-phrase match so 'lanjutkan' does not also count as 'lanjut'.
    return (' ' + label + ' ').indexOf(' ' + cue + ' ') >= 0;
  }

  function classifyChoice(label) {
    var l = normalize(label);
    var proceed = 0, defer = 0, i;
    for (i = 0; i < PROCEED_CUES.length; i++) {
      if (containsCue(l, PROCEED_CUES[i])) proceed++;
    }
    for (i = 0; i < DEFER_CUES.length; i++) {
      if (containsCue(l, DEFER_CUES[i])) defer++;
    }
    return { proceed: proceed, defer: defer };
  }

  // Pure decision used by tryAutoChoice and by tests.
  // mode: 'safe' only picks a clearly-progressing option;
  // 'aggressive' falls back to the first (usually recommended) option.
  function pickChoice(labels, mode, guardSensitive) {
    if (!labels || !labels.length || mode === 'off') return -1;
    var scored = labels.map(function (label) {
      return { label: normalize(label), score: classifyChoice(label) };
    });
    function sensitive(item) {
      return !!containsAny(item.label, CHOICE_SENSITIVE);
    }
    var best = -1, bestScore = 0, tied = false;
    for (var i = 0; i < scored.length; i++) {
      var sc = scored[i].score;
      if (sc.proceed > 0 && sc.proceed > sc.defer) {
        if (sc.proceed > bestScore) { best = i; bestScore = sc.proceed; tied = false; }
        else if (sc.proceed === bestScore) { tied = true; }
      }
    }
    if (best >= 0 && !tied) {
      if (guardSensitive && sensitive(scored[best])) return -1;
      return best;
    }
    if (mode === 'aggressive' && scored.length >= 2) {
      var first = scored[0];
      if (first.score.defer > first.score.proceed) return -1;
      if (guardSensitive) {
        // Any sensitive option in the cluster stops the blind
        // first-option pick, not just a sensitive first option.
        for (var j = 0; j < scored.length; j++) {
          if (sensitive(scored[j])) return -1;
        }
      }
      return 0;
    }
    return -1;
  }

  function composerHasText() {
    try {
      var el = findComposer();
      if (!el) return false;
      return composerText(el).trim().length > 0;
    } catch (e) { /* ignore */ }
    return false;
  }

  function isSelected(el) {
    try {
      if (el.getAttribute('aria-pressed') === 'true') return true;
      if (el.getAttribute('aria-checked') === 'true') return true;
      if (el.getAttribute('aria-selected') === 'true') return true;
      var state = (el.getAttribute('data-state') || '').toLowerCase();
      if (state === 'checked' || state === 'on' || state === 'selected' ||
          state === 'active') return true;
    } catch (e) { /* ignore */ }
    return false;
  }

  function tryAutoChoice(cfg, working) {
    if (!cfg.autoChoice || cfg.autoChoice === 'off') return;
    if (working) return;               // a choice was likely already made
    if (composerHasText()) return;     // user is typing their own answer
    if (Date.now() - lastActionAt < 1500) return;

    var nodes = document.querySelectorAll(
      'button, [role="button"], [role="radio"], [role="option"]');
    var candidates = [];
    for (var i = 0; i < nodes.length; i++) {
      var el = nodes[i];
      if (!isVisible(el) || isSelected(el)) continue;
      if (inChatContent(el)) continue;
      var label = labelOf(el);
      if (label.length < 2 || label.length > 90) continue;
      if (classify(label)) continue;   // approval buttons are not choices
      var r = el.getBoundingClientRect();
      // Muse's option pills are wide, full-width rows.
      if (r.width < window.innerWidth * 0.5) continue;
      if (r.height < 30 || r.height > 96) continue;
      if (r.bottom < window.innerHeight * 0.3) continue;  // stale, scrolled away
      candidates.push({ el: el, label: label, top: r.top, bottom: r.bottom });
    }
    if (!candidates.length) return;
    candidates.sort(function (a, b) { return a.top - b.top; });

    // Cluster consecutive pills; take the last cluster on screen.
    var clusters = [[candidates[0]]];
    for (var c = 1; c < candidates.length; c++) {
      var prev = candidates[c - 1];
      if (candidates[c].top - prev.top < 110) {
        clusters[clusters.length - 1].push(candidates[c]);
      } else {
        clusters.push([candidates[c]]);
      }
    }
    var cluster = clusters[clusters.length - 1];
    if (cluster.length > 6) return;

    var labels = cluster.map(function (item) { return item.label; });
    var hash = labels.join('|');
    if (choiceHashes[hash] && Date.now() - choiceHashes[hash] < 60000) return;

    var idx = pickChoice(labels, cfg.autoChoice, cfg.guardSensitive);
    if (idx < 0) return;

    if (cfg.guardSensitive) {
      var ctx = ancestorText(cluster[idx].el, 6);
      var cue = containsAny(ctx, SENSITIVE_CUES);
      if (cue) {
        choiceHashes[hash] = Date.now();
        post('auto_blocked_sensitive', { label: labels[idx], cue: cue });
        return;
      }
    }

    choiceHashes[hash] = Date.now();
    for (var m = 0; m < cluster.length; m++) {
      try {
        cluster[m].el.setAttribute('data-museng-clicked', String(Date.now()));
      } catch (e) { /* ignore */ }
    }
    doClick(cluster[idx], 'auto_choice');
  }

  // ---- Auto-continue / auto-retry ----
  function tryAutoContinueRetry(cfg, working) {
    // Streaks reset on URL change (scanState) or after a long idle
    // gap — never merely because Muse is working, which used to
    // reset the cap on every scan and made it meaningless (M5/S2).
    if (working) return;
    var nowMs = Date.now();
    if (lastContinueAt && nowMs - lastContinueAt > 600000) continueStreak = 0;
    if (lastRetryAt && nowMs - lastRetryAt > 600000) retryStreak = 0;
    if (composerHasText()) return;
    if (Date.now() - lastActionAt < 2000) return;
    var nodes = document.querySelectorAll('button, [role="button"]');
    for (var i = 0; i < nodes.length; i++) {
      var el = nodes[i];
      if (!isVisible(el) || isSelected(el)) continue;
      if (inChatContent(el)) continue;
      var label = labelOf(el);
      var isContinue = label === 'lanjutkan' || label === 'continue' ||
        label === 'continue generating' || label === 'lanjutkan respons' ||
        label === 'resume' || label === 'lanjutkan jawaban';
      var isRetry = label === 'coba lagi' || label === 'retry' ||
        label === 'try again' || label === 'coba kembali';
      if (cfg.guardSensitive && (isContinue || isRetry)) {
        var sctx = ancestorText(el, 3);
        var scue = containsAny(sctx, SENSITIVE_CUES);
        if (scue) {
          var shash = 'cr|' + label + '|' + scue;
          if (!blockedHashes[shash]) {
            if (Object.keys(blockedHashes).length > 100) blockedHashes = {};
            blockedHashes[shash] = Date.now();
            post('auto_blocked_sensitive', { label: label, cue: scue });
          }
          continue;
        }
      }
      if (isContinue && cfg.autoContinue && continueStreak < 5) {
        if (recentlyClicked(el, 10000)) return;
        continueStreak++;
        lastContinueAt = Date.now();
        doClick({ el: el, label: label, kind: 'continue' }, 'auto_continue');
        return;
      }
      if (isRetry && cfg.autoRetry && retryStreak < 3 &&
          Date.now() - lastRetryAt > 15000) {
        var ctx = ancestorText(el, 6);
        var errorCue = containsAny(ctx, [
          'error', 'gagal', 'failed', 'terputus', 'koneksi', 'connection',
          'timeout', 'jaringan', 'network', 'tidak dapat', 'unable'
        ]);
        if (!errorCue && label !== 'retry' && label !== 'try again') continue;
        if (recentlyClicked(el, 15000)) return;
        retryStreak++;
        lastRetryAt = Date.now();
        doClick({ el: el, label: label, kind: 'retry' }, 'auto_retry');
        return;
      }
    }
  }


  function pruneHashes() {
    var now = Date.now();
    if (now - lastPruneAt < 60000) return;
    lastPruneAt = now;
    var k;
    for (k in blockedHashes) {
      if (now - blockedHashes[k] > 600000) delete blockedHashes[k];
    }
    for (k in choiceHashes) {
      if (now - choiceHashes[k] > 600000) delete choiceHashes[k];
    }
    if (Object.keys(blockedHashes).length > 100) blockedHashes = {};
    if (Object.keys(choiceHashes).length > 100) choiceHashes = {};
  }

  function hasPendingApproval() {
    try {
      var items = clickables();
      for (var i = 0; i < items.length; i++) {
        if (items[i].kind !== 'confirm'
            && items[i].kind !== 'deny') return true;
      }
    } catch (e) { /* ignore */ }
    return false;
  }

  // Deteksi auth struktural: cue elemen login/password/form vs
  // cue sesi masuk (composer/pesan chat). Tidak membaca teks
  // seluruh body di jalur scan/auth — innerText body memaksa
  // layout halaman chat besar, mahal apalagi saat parked.
  // Cue masuk menang atas cue login: dialog ganti kata sandi di
  // atas chat (password + composer) bukan logged_out. Cue login
  // tanpa cue masuk = logged_out; tidak ada keduanya = unknown
  // (halaman masih memuat).
  var LOGIN_CUE_SELECTOR =
    'input[type="password"], input[type="email"], ' +
    'input[autocomplete="email"], input[autocomplete="username"], ' +
    'form[action*="login"], form[action*="sign-in"], ' +
    'form[action*="signin"], form[action*="auth"], ' +
    'a[href*="/login"], a[href*="/sign-in"], a[href*="/signin"], ' +
    'a[href*="/auth/"], [data-testid*="login"], ' +
    '[data-testid*="sign-in"], [data-testid*="signin"], ' +
    '[aria-label*="Sign in"], [aria-label*="Log in"], ' +
    '[aria-label*="Continue with"], [aria-label*="Lanjutkan dengan"]';
  var AUTHED_CUE_SELECTOR =
    'textarea, [contenteditable="true"], [data-message-author-role]';
  function detectAuthState() {
    try {
      var loginCue = !!document.querySelector(LOGIN_CUE_SELECTOR);
      var authedCue = !!document.querySelector(AUTHED_CUE_SELECTOR);
      if (loginCue && !authedCue) return 'logged_out';
      if (authedCue) return 'authenticated';
      return 'unknown';
    } catch (e) { return 'unknown'; }
  }

  function scanState(cfg) {
    try {
      if (location.href !== lastUrl) {
        // New conversation/page: streaks and one-shot hashes from
        // the old page must not carry over (M5).
        lastUrl = location.href;
        continueStreak = 0;
        retryStreak = 0;
        blockedHashes = {};
        choiceHashes = {};
        lastStateHash = '';
      }
      pruneHashes();
      var auth = detectAuthState();
      var working = !!document.querySelector(
        '[aria-label*="Stop"], [aria-label*="stop"], [aria-label*="Berhenti"], ' +
        '[aria-label*="berhenti"], [data-testid*="stop"]');
      var bot = auth === 'logged_out' ? 'needs_auth' : (working ? 'working' : 'idle');
      var pendingApproval = auth === 'authenticated' && hasPendingApproval();
      var hash = auth + '|' + bot + '|' + (pendingApproval ? 'card' : '');
      if (hash !== lastStateHash) {
        lastStateHash = hash;
        post('state', { authState: auth, botState: bot, url: location.href,
                        pendingApproval: pendingApproval });
      }
      if (auth === 'authenticated' && !automationPaused) {
        var before = lastActionAt;
        if (cfg.autoApprove) tryAutoApprove(cfg);
        if (lastActionAt === before) tryAutoChoice(cfg, working);
        if (lastActionAt === before) tryAutoContinueRetry(cfg, working);
      }
    } catch (e) { /* never break the page */ }
  }

  function scan() {
    // H3: background/parked tetap scan (lebih jarang) supaya
    // otomasi/status tetap jalan di luar layar. getConfig di
    // sini yang memperbarui parkedMode dari native.
    scanState(getConfig());
  }

  // Coalesce: maksimal satu scan terjadwal yang menunggu.
  // Permintaan baru yang lebih lambat dibuang (scan yang sudah
  // menunggu menutupinya); yang lebih cepat memajukan jadwal.
  // Observer + scheduleScan pasca-klik tidak menumpuk timer.
  function requestScan(delay) {
    var d = Math.max(0, delay || 0);
    var deadline = Date.now() + d;
    if (scanTimer !== null) {
      if (deadline >= scanTimerAt) return false;
      clearTimeout(scanTimer);
    }
    scanTimerAt = deadline;
    scanTimer = setTimeout(function () {
      scanTimer = null;
      scanTimerAt = 0;
      scan();
    }, d);
    return true;
  }

  function scheduleScan(delay) {
    return requestScan(delay);
  }

  function scheduleHeartbeat() {
    if (heartbeatTimer !== null) clearTimeout(heartbeatTimer);
    heartbeatTimer = setTimeout(heartbeat,
      loopDelayMs(parkedMode, document.hidden));
  }

  function heartbeat() {
    heartbeatTimer = null;
    // Scan heartbeat menutupi scan terjadwal yang menunggu:
    // batalkan supaya tidak scan dua kali berdekatan.
    if (scanTimer !== null) {
      clearTimeout(scanTimer);
      scanTimer = null;
      scanTimerAt = 0;
    }
    scan();
    scheduleHeartbeat();
  }

  // H4: the chat composer is a textarea or contenteditable — never
  // an input[type=text] (that is a search box). Search-like fields
  // are excluded; chat-like labels win when several are visible.
  function findComposer() {
    var candidates = document.querySelectorAll(
      'textarea:not([disabled]), [contenteditable="true"][role="textbox"], ' +
      '[contenteditable="true"]');
    var best = null;
    var bestScore = -Infinity;
    for (var i = 0; i < candidates.length; i++) {
      var el = candidates[i];
      if (!isVisible(el)) continue;
      if (inChatContent(el)) continue;
      var hint = normalize(
        (el.getAttribute && (el.getAttribute('aria-label') || '')) + ' ' +
        (el.getAttribute && (el.getAttribute('placeholder') || '')) + ' ' +
        (el.getAttribute && (el.getAttribute('data-placeholder') || '')));
      if (containsAny(hint, ['cari', 'search', 'filter', 'find'])) continue;
      var score = i; // later in DOM usually = the main composer
      if (containsAny(hint, ['pesan', 'message', 'chat', 'tulis', 'write',
                             'ask', 'tanya', 'prompt', 'kirim'])) score += 100;
      if (el.tagName === 'TEXTAREA') score += 10;
      var r = el.getBoundingClientRect();
      if (r && r.bottom > window.innerHeight * 0.5) score += 5;
      if (score > bestScore) { bestScore = score; best = el; }
    }
    return best;
  }

  function composerText(el) {
    if (!el) return '';
    var v = el.value != null ? el.value : (el.innerText || el.textContent || '');
    return String(v);
  }

  function fillComposerEl(el, msg) {
      el.focus();
      if (el.tagName === 'TEXTAREA' || el.tagName === 'INPUT') {
        var proto = el.tagName === 'TEXTAREA'
          ? HTMLTextAreaElement.prototype : HTMLInputElement.prototype;
        var setter = Object.getOwnPropertyDescriptor(proto, 'value');
        if (setter && setter.set) setter.set.call(el, msg); else el.value = msg;
        el.dispatchEvent(new Event('input', { bubbles: true }));
        el.dispatchEvent(new Event('change', { bubbles: true }));
      } else {
        var ok = false;
        try {
          document.execCommand('selectAll', false, null);
          ok = document.execCommand('insertText', false, msg);
        } catch (e) { ok = false; }
        if (!ok) {
          el.textContent = msg;
          el.dispatchEvent(new InputEvent('input',
            { bubbles: true, inputType: 'insertText', data: msg }));
        }
      }
  }

  // Fill the chat composer without sending. Returns OK /
  // NOT_FOUND / COMPOSER_BUSY (a different draft is present and is
  // never overwritten) / FILL_FAILED (page rejected the value).
  window.__musengFillComposer = function (t, msg) {
    if (!tokenOk(t)) return 'UNAUTHORIZED';
    try {
      var el = findComposer();
      if (!el) return 'NOT_FOUND';
      var existing = composerText(el).trim();
      if (existing && existing !== String(msg).trim()) return 'COMPOSER_BUSY';
      if (!existing) fillComposerEl(el, msg);
      var after = composerText(el).replace(/\r\n/g, '\n').trim();
      if (after !== String(msg).replace(/\r\n/g, '\n').trim()) {
        return 'FILL_FAILED';
      }
      return 'OK';
    } catch (e) {
      return 'ERR:' + String(e);
    }
  };

  // ---- Discussion auto-send (only ever called by the native side
  // inside a 2-account discussion the user explicitly started) ----
  // A send button is safe ONLY when its whole label is a plain chat
  // send label. Anything carrying another object (uang/email/file/…)
  // or another action is never clicked, even if it contains "kirim".
  var SAFE_SEND_LABELS = [
    'send', 'kirim', 'send message', 'kirim pesan', 'send prompt',
    'kirim prompt', 'send chat', 'kirim chat'
  ];
  var DANGEROUS_SEND_CUES = [
    'uang', 'money', 'email', 'bayar', 'pay', 'payment', 'transfer',
    'delete', 'hapus', 'remove', 'file', 'lokasi', 'location',
    'password', 'sandi', 'otp', 'verifikasi', 'verification',
    'checkout', 'beli', 'buy', 'order', 'pesan sekarang', 'submit order',
    'bagikan', 'share', 'install', 'pasang', 'download', 'unduh',
    'reset', 'format', 'tutup akun', 'close account'
  ];

  // Pure decision used by findSendButton and by tests.
  // Returns 'safe' | 'danger' | null.
  function classifySendLabel(label) {
    var l = normalize(label);
    if (!l || l.length > 40) return null;
    if (SAFE_SEND_LABELS.indexOf(l) >= 0) return 'safe';
    if (containsAny(l, DANGEROUS_SEND_CUES)) return 'danger';
    if (containsAny(l, SENSITIVE_CUES)) return 'danger';
    return null;
  }

  function sharesAncestor(a, b, levels) {
    var seen = [];
    var node = a;
    for (var i = 0; i < levels && node; i++) {
      seen.push(node);
      node = node.parentElement;
    }
    node = b;
    for (var j = 0; j < levels && node; j++) {
      if (seen.indexOf(node) >= 0) return true;
      node = node.parentElement;
    }
    return false;
  }

  function findSendButton(composer) {
    var nodes = document.querySelectorAll(
      'button, [role="button"], input[type="submit"]');
    var best = null;
    var bestScore = Infinity;
    var cr = composer && composer.getBoundingClientRect
      ? composer.getBoundingClientRect() : null;
    for (var i = 0; i < nodes.length; i++) {
      var el = nodes[i];
      if (!isVisible(el)) continue;
      if (inChatContent(el)) continue;
      if (classifySendLabel(labelOf(el)) !== 'safe') continue;
      var score = 0;
      if (cr) {
        var r = el.getBoundingClientRect();
        var dx = (r.left + r.width / 2) - (cr.left + cr.width / 2);
        var dy = (r.top + r.height / 2) - (cr.top + cr.height / 2);
        score = Math.sqrt(dx * dx + dy * dy);
        // The real composer send button sits next to the composer,
        // usually inside the same container; far-away lookalikes lose.
        if (!sharesAncestor(el, composer, 6)) score += 600;
        if (Math.abs(dy) > 220) score += 600;
      }
      if (score < bestScore) { bestScore = score; best = el; }
    }
    return best;
  }

  function clickElement(el) {
    try { el.focus(); } catch (e) { /* ignore */ }
    try {
      var opts = { bubbles: true, cancelable: true, view: window };
      el.dispatchEvent(new PointerEvent('pointerdown', opts));
      el.dispatchEvent(new MouseEvent('mousedown', opts));
      el.dispatchEvent(new PointerEvent('pointerup', opts));
      el.dispatchEvent(new MouseEvent('mouseup', opts));
    } catch (e) { /* PointerEvent may not exist everywhere */ }
    el.click();
  }

  // Fill + send. Returns:
  // 'SENT'         safe send button clicked
  // 'SENT_ENTER'   no safe button; Enter dispatched (native verifies
  //                the composer actually cleared / Muse started)
  // 'FILLED_NO_SEND' text is in the composer, nothing was sent
  // 'COMPOSER_BUSY'  user draft already in composer; left untouched
  // 'NOT_FOUND'    no composer on the page
  window.__musengSendComposer = function (t, msg) {
    if (!tokenOk(t)) return 'UNAUTHORIZED';
    try {
      var el = findComposer();
      if (!el) return 'NOT_FOUND';
      var existing = composerText(el).trim();
      if (existing && existing !== String(msg).trim()) return 'COMPOSER_BUSY';
      if (!existing) fillComposerEl(el, msg);
      if (composerText(el).replace(/\r\n/g, '\n').trim()
          !== String(msg).replace(/\r\n/g, '\n').trim()) {
        return 'FILLED_NO_SEND';
      }
      return clickSendEl(el);
    } catch (e) {
      return 'ERR:' + String(e);
    }
  };

  // Click the safe send button for text already in the composer
  // (native side fills first, waits ~1s so the UI can enable the
  // button, then calls this). Same return values as above.
  // When expected text is given (discussion turns), the composer
  // must still contain exactly that text; if the user typed over it
  // or the page changed it, nothing is sent ('COMPOSER_CHANGED').
  window.__musengClickSend = function (t, expected) {
    if (!tokenOk(t)) return 'UNAUTHORIZED';
    try {
      var el = findComposer();
      if (!el) return 'NOT_FOUND';
      var current = composerText(el).replace(/\r\n/g, '\n').trim();
      if (!current) return 'FILLED_NO_SEND';
      if (expected != null
          && current !== String(expected).replace(/\r\n/g, '\n').trim()) {
        return 'COMPOSER_CHANGED';
      }
      return clickSendEl(el);
    } catch (e) {
      return 'ERR:' + String(e);
    }
  };

  // Clear the composer only if it still holds exactly the expected
  // (unsent discussion) prompt. Returns 'CLEARED' / 'CHANGED' /
  // 'NOT_FOUND'. A user draft typed over it is never erased.
  window.__musengClearComposerIf = function (t, expected) {
    if (!tokenOk(t)) return 'UNAUTHORIZED';
    try {
      var el = findComposer();
      if (!el) return 'NOT_FOUND';
      var current = composerText(el).replace(/\r\n/g, '\n').trim();
      if (current !== String(expected).replace(/\r\n/g, '\n').trim()) {
        return 'CHANGED';
      }
      fillComposerEl(el, '');
      return composerText(el).trim() ? 'CHANGED' : 'CLEARED';
    } catch (e) {
      return 'ERR:' + String(e);
    }
  };

  function clickSendEl(el) {
      var btn = findSendButton(el);
      if (btn) {
        clickElement(btn);
        lastActionAt = Date.now();
        return 'SENT';
      }
      try {
        el.focus();
        var types = ['keydown', 'keypress', 'keyup'];
        for (var i = 0; i < types.length; i++) {
          el.dispatchEvent(new KeyboardEvent(types[i], {
            key: 'Enter', code: 'Enter', keyCode: 13, which: 13,
            bubbles: true, cancelable: true
          }));
        }
        lastActionAt = Date.now();
        return 'SENT_ENTER';
      } catch (e) {
        return 'FILLED_NO_SEND';
      }
  }

  function isWorkingNow() {
    return !!document.querySelector(
      '[aria-label*="Stop"], [aria-label*="stop"], [aria-label*="Berhenti"], ' +
      '[aria-label*="berhenti"], [data-testid*="stop"]');
  }

  function needsAuthNow() {
    // Jalur auth yang sama dengan scan: struktural, tanpa
    // membaca teks seluruh body.
    return detectAuthState() === 'logged_out';
  }

  // Last assistant message text ('' when none is readable yet).
  // Ekstraksi balasan berlapis (akar bug diskusi: selector lama
  // data-message-author-role/markdown tidak cocok muse.ai,
  // sehingga balasan nyata tidak pernah tertangkap).
  var REPLY_SELECTORS = [
    ['assistant-role', '[data-message-author-role="assistant"]'],
    ['message-testid', '[data-testid*="message"]'],
    ['main-prose', 'main [class*="prose"]'],
    ['main-article', 'main article'],
    ['main-markdown', '[role="main"] [class*="markdown"], main [class*="markdown"]'],
    ['article', 'article'],
    ['markdown', '.markdown']
  ];
  function cleanReplyText(t) {
    return String(t || '').replace(/\r\n/g, '\n').trim();
  }
  function bodyTailReply() {
    var body = cleanReplyText(document.body
      && (document.body.innerText || document.body.textContent));
    if (!body) return '';
    var frame = body.lastIndexOf('[Diskusi Tim My Muses');
    if (frame >= 0) {
      var endMark = body.indexOf('Aja yang memutuskan.', frame);
      if (endMark >= 0) {
        return cleanReplyText(
          body.slice(endMark + 'Aja yang memutuskan.'.length))
          .slice(0, 4000);
      }
      return '';
    }
    return body.slice(-4000);
  }
  function extractReply() {
    var total = 0;
    for (var s = 0; s < REPLY_SELECTORS.length; s++) {
      var nodes = [];
      try {
        nodes = document.querySelectorAll(REPLY_SELECTORS[s][1]);
      } catch (e) { nodes = []; }
      total += nodes.length;
      for (var i = nodes.length - 1; i >= 0; i--) {
        var t = cleanReplyText(
          nodes[i].innerText || nodes[i].textContent);
        if (t.length >= 2
            && t.indexOf('[Diskusi Tim My Muses') < 0) {
          return { text: t.slice(0, 4000),
            source: REPLY_SELECTORS[s][0],
            candidateCount: total, nodeCount: nodes.length };
        }
      }
    }
    // Fallback body hanya di halaman chat ber-main; halaman
    // login/settings tanpa main tidak dibaca body-nya.
    var hasMain = false;
    try {
      hasMain = !!document.querySelector('main, [role="main"]');
    } catch (e) { hasMain = false; }
    var tail = hasMain ? bodyTailReply() : '';
    return { text: tail, source: tail ? 'body-tail' : 'none',
      candidateCount: total, nodeCount: 0 };
  }
  function composerDraftKind(el) {
    if (!el) return 'empty';
    var t = composerText(el).trim();
    if (!t) return 'empty';
    if (t.indexOf('[Diskusi Tim My Muses') >= 0) {
      return 'discussion-leftover';
    }
    return 'user';
  }

  window.__musengLastReply = function (t) {
    if (!tokenOk(t)) return '';
    try { return extractReply().text; } catch (e) { return ''; }
  };

  // One-call probe for the native discussion engine.
  window.__musengProbe = function (t) {
    var empty = { composer: false, composerEmpty: false,
      working: false, needsAuth: false, pendingApproval: false,
      lastReply: '', lastReplySource: 'none',
      replyCandidateCount: 0, replyNodeCount: 0,
      composerDraftKind: 'empty', composerDraft: '' };
    if (!tokenOk(t)) return JSON.stringify(empty);
    try {
      var el = findComposer();
      var auth = needsAuthNow();
      // Halaman login: jangan baca body untuk balasan.
      var reply = auth
        ? { text: '', source: 'none', candidateCount: 0,
            nodeCount: 0 }
        : extractReply();
      return JSON.stringify({
        composer: !!el,
        composerEmpty: el ? !composerText(el).trim() : false,
        working: isWorkingNow(),
        needsAuth: auth,
        pendingApproval: hasPendingApproval(),
        lastReply: reply.text,
        lastReplySource: reply.source,
        replyCandidateCount: reply.candidateCount,
        replyNodeCount: reply.nodeCount,
        composerDraftKind: composerDraftKind(el),
        composerDraft: el ? composerText(el).slice(0, 4000) : ''
      });
    } catch (e) {
      return JSON.stringify(empty);
    }
  };

  window.__musengExtractTranscript = function (t) {
    if (!tokenOk(t)) return '';
    try {
      var selectors = ['[data-message-author-role]', 'article', '.markdown'];
      for (var s = 0; s < selectors.length; s++) {
        var nodes = document.querySelectorAll(selectors[s]);
        if (!nodes.length) continue;
        var parts = [];
        var start = Math.max(0, nodes.length - 10);
        for (var i = start; i < nodes.length; i++) {
          var t = (nodes[i].innerText || '').trim();
          if (t.length < 4) continue;
          var role = nodes[i].getAttribute &&
                     nodes[i].getAttribute('data-message-author-role');
          var prefix = role === 'user' ? 'User: '
                     : (role === 'assistant' ? 'Muse: ' : '');
          parts.push(prefix + t.slice(0, 800));
        }
        if (parts.length) return parts.join('\n\n').slice(-3500);
      }
      return ((document.body && document.body.innerText) || '').trim().slice(-3200);
    } catch (e) {
      return '';
    }
  };

  // ---- Downloads -------------------------------------------------
  // muse.ai attachments are usually fetched by the page, turned
  // into a blob: URL, clicked via a temporary <a download>, then
  // revoked immediately. The native side only learns about it
  // afterwards (DownloadListener -> evaluateJavascript), by which
  // time fetch(blobUrl) fails: that was the "Unduhan gagal (fetch)"
  // bug. So retain every Blob handed to createObjectURL (capped)
  // and intercept download clicks while the blob is still alive.
  var blobRegistry = {};   // url -> Blob
  var blobRegistryOrder = [];
  var blobRegistryBytes = 0;
  // Audit v4.3.1: registry dibatasi byte, bukan cuma jumlah.
  // Total tertahan maks 25 MB (satu file unduhan terbesar);
  // entri tertua dibuang dulu, blob >25 MB tidak ditahan sama
  // sekali (unduhannya memang ditolak too_large).
  var BLOB_REGISTRY_MAX_BYTES = 25 * 1024 * 1024;
  var BLOB_REGISTRY_MAX_COUNT = 8;
  function blobSize(blob) {
    return (blob && typeof blob.size === 'number' && blob.size > 0)
      ? blob.size : 0;
  }
  function forgetBlob(url) {
    if (blobRegistry[url]) {
      blobRegistryBytes -= blobSize(blobRegistry[url]);
      delete blobRegistry[url];
    }
    var i = blobRegistryOrder.indexOf(url);
    if (i >= 0) blobRegistryOrder.splice(i, 1);
  }
  function rememberBlob(url, blob) {
    try {
      if (!url || !blob) return;
      var size = blobSize(blob);
      if (size > BLOB_REGISTRY_MAX_BYTES) { forgetBlob(url); return; }
      if (blobRegistry[url]) {
        blobRegistryBytes -= blobSize(blobRegistry[url]);
        var at = blobRegistryOrder.indexOf(url);
        if (at >= 0) blobRegistryOrder.splice(at, 1);
      }
      blobRegistry[url] = blob;
      blobRegistryOrder.push(url);
      blobRegistryBytes += size;
      while (blobRegistryOrder.length > BLOB_REGISTRY_MAX_COUNT
          || blobRegistryBytes > BLOB_REGISTRY_MAX_BYTES) {
        forgetBlob(blobRegistryOrder[0]);
      }
    } catch (e) { /* registry is best-effort */ }
  }
  try {
    if (window.URL && URL.createObjectURL && !URL.__musengWrapped) {
      var origCreate = URL.createObjectURL.bind(URL);
      var origRevoke = URL.revokeObjectURL
        ? URL.revokeObjectURL.bind(URL) : null;
      URL.createObjectURL = function (obj) {
        var u = origCreate(obj);
        rememberBlob(u, obj);
        return u;
      };
      if (origRevoke) {
        URL.revokeObjectURL = function (u) {
          // Keep our Blob reference: FileReader can still read the
          // object itself after the URL is revoked.
          return origRevoke(u);
        };
      }
      URL.__musengWrapped = true;
    }
  } catch (e) { /* older WebView: fetch path below still applies */ }

  function sendBlobToNative(blob, filename, mime) {
    if (!blob || blob.size === 0) {
      post('download_error', { reason: 'empty' });
      return;
    }
    if (blob.size > 25 * 1024 * 1024) {
      post('download_error', { reason: 'too_large', size: blob.size });
      return;
    }
    var reader = new FileReader();
    reader.onload = function () {
      var dataUrl = String(reader.result || '');
      var comma = dataUrl.indexOf(',');
      post('blob_download', {
        filename: filename || 'unduhan',
        mime: mime || blob.type || 'application/octet-stream',
        base64: comma >= 0 ? dataUrl.slice(comma + 1) : ''
      });
    };
    reader.onerror = function () { post('download_error', { reason: 'read' }); };
    reader.readAsDataURL(blob);
  }

  function fetchBlobFallback(url, filename, mime) {
    // XHR as a second path; credentials included so a same-origin
    // https file URL carries the muse.ai session cookies.
    try {
      var xhr = new XMLHttpRequest();
      xhr.open('GET', url, true);
      xhr.responseType = 'blob';
      xhr.withCredentials = true;
      xhr.onload = function () {
        if (xhr.status >= 200 && xhr.status < 300 && xhr.response) {
          sendBlobToNative(xhr.response, filename, mime);
        } else {
          post('download_error', { reason: 'http', status: xhr.status });
        }
      };
      xhr.onerror = function () {
        post('download_error', { reason: 'fetch' });
      };
      xhr.send();
    } catch (e) {
      post('download_error', { reason: 'fetch' });
    }
  }

  function downloadBlobInternal(url, filename, mime) {
    var retained = blobRegistry[url];
    if (retained) { sendBlobToNative(retained, filename, mime); return; }
    try {
      fetch(url, { credentials: 'include' }).then(function (resp) {
        if (!resp.ok) throw new Error('http ' + resp.status);
        return resp.blob();
      }).then(function (blob) {
        sendBlobToNative(blob, filename, mime);
      }).catch(function () {
        fetchBlobFallback(url, filename, mime);
      });
    } catch (e) {
      fetchBlobFallback(url, filename, mime);
    }
  }

  var FILE_EXT_RE = /\.(apk|zip|rar|7z|tar|gz|tgz|pdf|docx?|xlsx?|pptx?|csv|txt|md|json|mp3|wav|ogg|mp4|mov|mkv|webm|png|jpe?g|gif|webp|epub|ics|vcf)(\?|#|$)/i;
  function interceptDownloadClick(ev) {
    try {
      var el = ev.target;
      var a = (el && el.closest) ? el.closest('a[href]') : null;
      if (!a) return;
      var href = a.href || '';
      var name = a.getAttribute('download');
      var isBlobOrData = href.indexOf('blob:') === 0
        || href.indexOf('data:') === 0;
      var isHttpsFile = href.indexOf('https://') === 0
        && (name !== null || FILE_EXT_RE.test(href));
      if (!isBlobOrData && !isHttpsFile) return;
      // We handle it: letting the WebView navigate renders binary
      // attachments as garbage text instead of downloading them.
      ev.preventDefault();
      ev.stopPropagation();
      if (isBlobOrData) {
        downloadBlobInternal(href, name || 'unduhan', '');
      } else {
        post('https_download', { url: href, filename: name || '' });
      }
    } catch (e) { /* never break page clicks */ }
  }
  try {
    document.addEventListener('click', interceptDownloadClick, true);
  } catch (e) { /* native DownloadListener remains as fallback */ }

  // Download a blob: URL through the native side (chunked base64).
  window.__musengDownloadBlob = function (t, url, filename, mime) {
    if (!tokenOk(t)) return 'UNAUTHORIZED';
    try {
      downloadBlobInternal(url, filename, mime);
      return 'STARTED';
    } catch (e) {
      return 'ERR:' + String(e);
    }
  };

  function start() {
    try {
      var observer = new MutationObserver(function () {
        // Parked: debounce 1 dtk — mutasi beruntun ter-coalesce
        // jadi satu scan, dan auto-approve/auto-choice parked
        // tetap jalan lewat jalur ini. Terlihat: 350 ms seperti
        // sebelumnya; hidden non-parked: 6 dtk.
        requestScan(observerDelayMs(parkedMode, document.hidden));
      });
      if (document.body) {
        observer.observe(document.body, { childList: true, subtree: true });
      }
    } catch (e) { /* heartbeat below still covers us */ }
    // Heartbeat adaptif: parked 15 dtk, hidden 6 dtk, terlihat
    // 1,5 dtk. Scan pertama jalan sekarang juga (sekalian
    // mempelajari parkedMode dari config native).
    heartbeat();
    scheduleScan(600);
    scheduleScan(1600); // ter-coalesce ke scan 600 ms di atas
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', start);
  } else {
    start();
  }

  // Exposed for automated tests only.
  window.__musengTest = { normalize: normalize, classify: classify,
                          classifyChoice: classifyChoice, pickChoice: pickChoice,
                          classifySendLabel: classifySendLabel,
                          findComposer: findComposer,
                          hasPendingApproval: hasPendingApproval,
                          sameApprovalCard: sameApprovalCard,
                          rememberBlob: rememberBlob,
                          blobRegistry: blobRegistry,
                          blobRegistryBytes: function () {
                            return blobRegistryBytes;
                          },
                          blobRegistryOrder: function () {
                            return blobRegistryOrder.slice();
                          },
                          downloadBlobInternal: downloadBlobInternal,
                          PARKED_HEARTBEAT_MS: PARKED_HEARTBEAT_MS,
                          PARKED_OBSERVER_MS: PARKED_OBSERVER_MS,
                          HIDDEN_LOOP_MS: HIDDEN_LOOP_MS,
                          HIDDEN_OBSERVER_MS: HIDDEN_OBSERVER_MS,
                          VISIBLE_LOOP_MS: VISIBLE_LOOP_MS,
                          VISIBLE_OBSERVER_MS: VISIBLE_OBSERVER_MS,
                          loopDelayMs: loopDelayMs,
                          observerDelayMs: observerDelayMs,
                          requestScan: requestScan,
                          scan: scan,
                          detectAuthState: detectAuthState,
                          isParked: function () { return parkedMode; },
                          hasPendingScan: function () {
                            return scanTimer !== null;
                          },
                          resetApproveThrottle: function () {
                            lastActionAt = 0;
                            window.__musengAwaitConfirm = 0;
                          } };
})();

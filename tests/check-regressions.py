#!/usr/bin/env python3
"""Kunci regresi statis untuk bug yang sudah diperbaiki.

Tiap cek menamai bug-nya; bila pola perbaikan hilang dari kode,
gate gagal sebelum build. Ini pelengkap tes JVM/bridge, bukan
pengganti uji HP fisik.
"""
import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
MAIN = "app/src/main/java/id/jek/museng/MainActivity.java"
BRIDGE = "app/src/main/assets/bridge.js"


def read(rel):
    with open(os.path.join(ROOT, rel), encoding="utf-8") as f:
        return f.read()


CHECKS = []


def check(name, cond):
    CHECKS.append((name, bool(cond)))


BANNED_INSETS_API = "getInsets" + "IgnoringVisibility"
HELPER = "app/src/main/java/id/jek/museng/ImeInsetsWatcher.java"


def scan_insets(files):
    """files: dict path->isi. Kembalikan daftar pelanggaran."""
    bad = []
    for path, text in files.items():
        if BANNED_INSETS_API in text:
            bad.append(path + ": API insets maksimum terlarang")
        for token in ("fitsSystemWindows", "adjustPan",
                      "SOFT_INPUT_ADJUST_PAN"):
            if token in text:
                bad.append(path + ": " + token + " terlarang")
        if path != HELPER:
            if "setOnApplyWindowInsetsListener" in text:
                bad.append(path + ": listener insets di luar helper")
            if ".getInsets(" in text:
                bad.append(path + ": getInsets di luar helper")
            if "WindowInsetsAnimationCompat" in text:
                bad.append(path + ": animasi insets di luar helper")
    return bad


def collect_insets_files():
    files = {}
    for base in ("app/src/main/java", "app/src/main/res"):
        for dirpath, _dirs, names in os.walk(os.path.join(ROOT, base)):
            for name in names:
                full = os.path.join(dirpath, name)
                rel = os.path.relpath(full, ROOT)
                with open(full, encoding="utf-8",
                          errors="replace") as f:
                    files[rel] = f.read()
    files["app/src/main/AndroidManifest.xml"] = read(
        "app/src/main/AndroidManifest.xml")
    return files


# --- Gate v1.0.0: cache otomatis / cap adaptif / bridge parked ---
def strip_code(text):
    """Kosongkan komentar + literal string/char, posisi dipertahankan
    agar token di komentar/string tidak jadi false positive."""
    out = []
    i, n = 0, len(text)
    state = None
    while i < n:
        c = text[i]
        two = text[i:i + 2]
        if state is None:
            if two == "//":
                state = "line"; out.append("  "); i += 2; continue
            if two == "/*":
                state = "block"; out.append("  "); i += 2; continue
            if text[i:i + 3] == '\"\"\"':
                state = "text"; out.append("   "); i += 3; continue
            if c in "\"'`":
                state = c; out.append(" "); i += 1; continue
            out.append(c); i += 1
        elif state == "line":
            out.append("\n" if c == "\n" else " ")
            if c == "\n":
                state = None
            i += 1
        elif state == "block":
            if two == "*/":
                out.append("  "); i += 2; state = None; continue
            out.append("\n" if c == "\n" else " "); i += 1
        elif state == "text":
            if text[i:i + 3] == '\"\"\"':
                out.append("   "); i += 3; state = None; continue
            out.append("\n" if c == "\n" else " "); i += 1
        else:  # literal string/char/template
            if c == "\\":
                out.append("  "); i += 2; continue
            out.append("\n" if c == "\n" else " ")
            if c == state or (c == "\n" and state != "`"):
                state = None
            i += 1
    return "".join(out)


_JAVA_KEYWORDS = {"if", "for", "while", "switch", "catch", "return",
                  "new", "else", "do", "synchronized"}
_JAVA_METHOD = re.compile(
    r"(?m)^[ \t]+(?:[\w<>\[\].,?]+[ \t]+)+(\w+)[ \t]*"
    r"\([^;{}]*\)\s*(?:throws[^{;]+)?\{")


def java_methods(stripped):
    """[(nama, awal, akhir)] tiap method, kurung kurawal dicocokkan."""
    methods = []
    for m in _JAVA_METHOD.finditer(stripped):
        if m.group(1) in _JAVA_KEYWORDS:
            continue
        depth = 0
        i = m.end() - 1
        while i < len(stripped):
            if stripped[i] == "{":
                depth += 1
            elif stripped[i] == "}":
                depth -= 1
                if depth == 0:
                    break
            i += 1
        methods.append((m.group(1), m.start(), i))
    return methods


def enclosing_method(methods, pos):
    inside = [(end - start, name) for name, start, end in methods
              if start <= pos <= end]
    return min(inside)[1] if inside else None


# Satu-satunya fungsi yang boleh menyentuh sesi/cookie/profil:
# logout, hapus akun, profil overlay ephemeral, restore snapshot.
DESTRUCTIVE_ALLOWED = {"logoutAccount", "confirmDeleteAccount",
                       "deleteOverlayProfile", "restore"}
DESTRUCTIVE_TOKENS = ("deleteAllData", "removeAllCookies",
                      "deleteProfile")


def scan_destructive_cache(files):
    """Cache otomatis tidak boleh menghapus sesi: token destruktif
    di luar fungsi logout/hapus/restore yang sudah ada = gagal,
    apalagi di konteks fungsi cache otomatis/CachePolicy."""
    bad = []
    for path, text in files.items():
        stripped = strip_code(text)
        methods = java_methods(stripped)
        for token in DESTRUCTIVE_TOKENS:
            for m in re.finditer(r"\b" + token + r"\s*\(", stripped):
                owner = enclosing_method(methods, m.start())
                if owner in DESTRUCTIVE_ALLOWED:
                    continue
                line = stripped[:m.start()].count("\n") + 1
                bad.append("%s:%d %s di %s" % (
                    path, line, token, owner or "luar fungsi"))
        # Jalur tidak langsung dari fungsi cache otomatis.
        for name, start, end in methods:
            body = stripped[start:end]
            is_auto_cache = (
                "CachePolicy" in body
                or (re.search(r"(?i)cache", name)
                    and re.search(r"(?i)auto|otomatis|limit|bersih|"
                                  r"clean|trim|prune", name)))
            if not is_auto_cache or name in DESTRUCTIVE_ALLOWED:
                continue
            for token in DESTRUCTIVE_TOKENS + (
                    "CookieSnapshots.restore", "logoutAccount",
                    "confirmDeleteAccount"):
                if token in body:
                    bad.append("%s: fungsi cache otomatis %s "
                               "memanggil %s" % (path, name, token))
    return sorted(set(bad))


# setMaxWarmTabs hanya dari Setelan (renderSettings), impor backup
# (importBackupJson), dan definisinya sendiri di Store.
SET_WARM_ALLOWED = {"renderSettings", "importBackupJson",
                    "setMaxWarmTabs"}


def scan_set_max_warm(files):
    """Cap adaptif runtime tidak menulis preset pengguna."""
    bad = []
    for path, text in files.items():
        stripped = strip_code(text)
        methods = java_methods(stripped)
        for m in re.finditer(r"\bsetMaxWarmTabs\s*\(", stripped):
            owner = enclosing_method(methods, m.start())
            if owner in SET_WARM_ALLOWED:
                continue
            line = stripped[:m.start()].count("\n") + 1
            bad.append("%s:%d setMaxWarmTabs di %s" % (
                path, line, owner or "luar fungsi"))
        for m in re.finditer(r"setMaxWarmTabs\s*\(([^)]*)\)",
                             stripped):
            arg = m.group(1)
            if "AdaptiveCapPolicy" in arg or re.search(
                    r"(?i)\b\w*(?:cap|effective)\w*\b", arg):
                bad.append("%s: setMaxWarmTabs(%s) dari cap "
                           "adaptif" % (path, arg.strip()))
        # Tulis prefs langsung melewati setter juga dilarang di
        # luar definisi setter Store.
        for m in re.finditer(r'putInt\s*\(\s*"maxWarmTabs"', text):
            owner = enclosing_method(methods, m.start())
            if owner != "setMaxWarmTabs":
                bad.append("%s: putInt maxWarmTabs di %s"
                           % (path, owner or "luar fungsi"))
    return sorted(set(bad))


def _js_functions(stripped):
    """[(nama, awal, akhir)] fungsi JS bernama."""
    funcs = []
    patterns = (r"function\s+(\w+)\s*\([^)]*\)\s*\{",
                r"(\w+)\s*=\s*function\s*\([^)]*\)\s*\{",
                r"(\w+)\s*:\s*function\s*\([^)]*\)\s*\{")
    seen = set()
    for pat in patterns:
        for m in re.finditer(pat, stripped):
            brace = m.end() - 1
            if brace in seen:
                continue
            seen.add(brace)
            depth = 0
            i = brace
            while i < len(stripped):
                if stripped[i] == "{":
                    depth += 1
                elif stripped[i] == "}":
                    depth -= 1
                    if depth == 0:
                        break
                i += 1
            funcs.append((m.group(1), m.start(), i))
    return funcs


_BODY_INNER_TEXT = re.compile(
    r"document\.body[^;\n]{0,60}innerText|\bbody\.innerText\b")


def scan_bridge_parked(bridge_text):
    """Bridge parked: heartbeat 15 detik dan jalur auth/scan
    parked tanpa membaca body innerText (mahal di tab latar)."""
    bad = []
    if "parked" not in bridge_text.lower():
        return ["bridge: mode parked belum ada"]
    heartbeat = (
        re.search(r"(?i)(?:parked|heartbeat)\w*\s*[:=]\s*"
                  r"(?:15000|15_000|15\s*\*\s*1000)", bridge_text)
        or re.search(r"(?i)parked\w*\s*\?\s*"
                     r"(?:15000|15_000|15\s*\*\s*1000)", bridge_text)
        or re.search(r"(?i)(?:15000|15\s*\*\s*1000)[^;\n]{0,60}"
                     r"parked", bridge_text))
    if not heartbeat:
        bad.append("bridge: heartbeat parked 15s tidak ditemukan")
    stripped = strip_code(bridge_text)
    funcs = _js_functions(stripped)
    # Dispatcher parked di luar fungsi auth/scan (mis. scan()/loop
    # memilih jalur parked) membuat body innerText jalur aktif sah.
    dispatch = False
    for name, start, end in funcs:
        if name in ("scanState", "needsAuthNow"):
            continue
        if re.search(r"(?i)if\s*\([^)]*parked",
                     stripped[start:end]):
            dispatch = True
    for name, start, end in funcs:
        body = stripped[start:end]
        inner = _BODY_INNER_TEXT.search(body)
        if "parked" in name.lower() and inner:
            bad.append("bridge: fungsi parked %s membaca "
                       "body innerText" % name)
        if name in ("scanState", "needsAuthNow") and inner \
                and not dispatch:
            guard = re.search(r"(?i)if\s*\([^)]*parked", body)
            if not guard or guard.start() > inner.start():
                bad.append("bridge: %s membaca body innerText "
                           "tanpa cabang parked sebelumnya" % name)
    return bad


def scan_update_repo(main_text, readme_text):
    """Update checker + README menunjuk repo baru MyMuses-v1,
    repo lama tidak boleh tersisa sebagai tujuan update."""
    bad = []
    old = re.compile(r"zakaria-11/MyMuses(?!-v1)")
    if old.search(main_text):
        bad.append("MainActivity: repo update lama masih ada")
    if "zakaria-11/MyMuses-v1" not in main_text:
        bad.append("MainActivity: konstanta repo MyMuses-v1 belum ada")
    if "api.github.com/repos/" not in main_text:
        bad.append("MainActivity: endpoint releases GitHub hilang")
    if old.search(readme_text):
        bad.append("README: repo lama masih disebut")
    if "zakaria-11/MyMuses-v1" not in readme_text:
        bad.append("README: repo MyMuses-v1 belum disebut")
    return bad


# --- Fase 1 v1.1.0: matriks kunci design hidup ---
def scan_recursion_ui(files):
    """Method UI tidak memanggil dirinya sendiri (rekursi
    applyBarColors v4.0.1 StackOverflow)."""
    bad = []
    for path, text in files.items():
        stripped = strip_code(text)
        for name, start, end in java_methods(stripped):
            # Hanya method cat UI sinkron; rekursi async/overload
            # sah (poll, attach, dirSize) bukan bug ini.
            if not (name.startswith("apply") and "Color" in name
                    or name in ("renderInternal", "applyAppearance",
                                "styleBottomNav", "refreshBottomNav",
                                "applyBarColors")):
                continue
            body = stripped[start:end]
            # buang deklarasi method itu sendiri
            brace = body.find("{")
            inner = body[brace + 1:] if brace >= 0 else body
            if re.search(r"(?:(?<![\w.])|this\.)" + re.escape(name)
                         + r"\s*\(", inner):
                # render() antre reentrant sah: renderQueued guard
                if name == "render" and "renderQueued" in inner:
                    continue
                bad.append("%s: rekursi %s" % (path, name))
    return bad


def scan_animator(files):
    """Animator hanya Anim.java; INFINITE hanya Anim;
    setIndeterminate dilarang; Overshoot/Bounce dilarang."""
    bad = []
    for path, text in files.items():
        stripped = strip_code(text)
        is_anim = path.endswith("/Anim.java")
        if not is_anim and (".animate()" in stripped
                            or "ValueAnimator" in stripped
                            or "ObjectAnimator" in stripped):
            bad.append(path + ": animator di luar Anim.java")
        if not is_anim and "INFINITE" in stripped:
            bad.append(path + ": INFINITE di luar Anim.java")
        if "setIndeterminate" in stripped:
            bad.append(path + ": setIndeterminate dilarang")
        if "Overshoot" in stripped or "Bounce" in stripped:
            bad.append(path + ": Overshoot/Bounce dilarang")
        if "RenderEffect" in stripped:
            bad.append(path + ": RenderEffect/blur dilarang")
        for tok in ("AlphaAnimation", "startAnimation",
                    "TransitionManager", "BlurMaskFilter",
                    "setRepeatCount(-1", "setRepeatCount( -1"):
            if tok in stripped:
                bad.append(path + ": animator alternatif " + tok)
    return bad


def scan_metadata(manifest_text):
    """Tiap meta-data wajib android:value (parse error v4.0.4)."""
    bad = []
    for m in re.finditer(r"<meta-data\b[^>]*?(?:/>|>)",
                         manifest_text, re.S):
        if "android:value" not in m.group(0) \
                and "android:resource" not in m.group(0):
            bad.append("meta-data tanpa android:value: "
                       + m.group(0)[:80])
    return bad


def scan_radio_all(files):
    """Radio/checkbox/switch hanya helper ber-ID, semua file."""
    bad = []
    for path, text in files.items():
        for widget in ("MaterialRadioButton", "MaterialCheckBox",
                       "SwitchMaterial"):
            n = text.count("new " + widget + "(")
            if n and not path.endswith("/MainActivity.java"):
                bad.append("%s: %s di luar helper" % (path, widget))
            if path.endswith("/MainActivity.java") and n > 1:
                bad.append("%s: %s %dx, helper saja" % (path, widget, n))
    return bad


def scan_web_scroll(main_text, watcher_text, bridge_text):
    """Scroll Web v1.1.1: insets CONSUMED, overlay visual tidak
    mengonsumsi, disallow intercept, CSS pan-y/85dvh."""
    bad = []
    if watcher_text.count("WindowInsetsCompat.CONSUMED") < 2:
        bad.append("watcher: insets tidak CONSUMED")
    if "WebScrollPolicy.overlayConsumesTouch(false)" not in main_text:
        bad.append("skeleton overlay masih mengonsumsi sentuhan")
    if "requestDisallowInterceptTouchEvent" not in main_text:
        bad.append("WebView tanpa disallow intercept parent")
    if "onInterceptTouchEvent" not in main_text:
        bad.append("webHost parkir tanpa intercept sentuhan bocor")
    if "touch-action:pan-y" not in bridge_text:
        bad.append("bridge tanpa touch-action pan-y")
    if "max-height:85dvh" not in bridge_text:
        bad.append("bridge tanpa sheet maks 85dvh")
    if "setLongClickable(true)" not in main_text:
        bad.append("WebView long-press seleksi tidak eksplisit")
    return bad


def main():
    main_java = read(MAIN)
    bridge = read(BRIDGE)
    store = read("app/src/main/java/id/jek/museng/Store.java")
    team = read("app/src/main/java/id/jek/museng/TeamData.java")
    manifest = read("app/src/main/AndroidManifest.xml")

    # --- Audit keamanan v4.3.0 ---
    check("HIGH intent: token internal diverifikasi tanpa CrashLog",
          "InternalIntentAuth" in main_java
          and "intentInjectionBlocked" not in main_java)
    check("HIGH intent: approve_all via intent tetap konfirmasi",
          "confirmApproveAll" in main_java)
    check("MEDIUM proxy fail-closed: tanpa addDirect",
          ".addDirect(" not in main_java)
    check("MEDIUM proxy: load pertama ditunda pendingProxyLoadIds",
          "pendingProxyLoadIds" in main_java)
    check("LOW bridge: gerbang eksak BridgeGatePolicy",
          "BridgeGatePolicy.accepts(json)" in main_java
          and 'contains("\\"blob_download\\"")' not in main_java)
    check("blob registry: cap byte 25MB + tertua dibuang",
          "BLOB_REGISTRY_MAX_BYTES" in bridge
          and "blobRegistryBytes" in bridge)
    check("proxy latar: warm-up+approve-all ensureProxy",
          main_java.count("ensureProxyForBackground(") >= 3
          and "proxy tidak terpasang" in main_java
          and "restoreActiveProxy" in main_java)
    intent_auth = read(
        "app/src/main/java/id/jek/museng/InternalIntentAuth.java")
    check("token intent: per proses, tidak persisten",
          "processToken" in intent_auth
          and "putString(PREF" not in intent_auth
          and "LEGACY_PREF" in intent_auth)
    check("PIN: hasil attach diperiksa fail-closed",
          "boolean attached = attach(rootFrame, lock" in main_java
          and "showLockScreen/attach" in main_java)
    check("LOW blob: decode setelah konfirmasi",
          "confirmDownload" in main_java)

    # --- Bridge Gunakan browser (bukti HP) ---
    check("bridge: label gunakan browser",
          "'gunakan browser'" in bridge)
    check("bridge: jangan gunakan = penolakan",
          "jangan gunakan" in bridge)

    # --- Dedupe approval (perintah Hapus) ---
    check("approval: semua tambah lewat addApproval dedupe",
          "team.approvals.add" not in main_java
          and main_java.count("team.addApproval(") >= 3)
    check("approval: migrasi dedupe+kedaluwarsa saat load",
          "migrateApprovals" in team)
    check("approval: permukaan form hapus, data lama utuh",
          "Approval Izin" not in main_java
          and "migrateApprovals" in team)

    # --- 6 bug fungsional audit ---
    for widget in ("MaterialRadioButton", "MaterialCheckBox",
                   "SwitchMaterial"):
        count = main_java.count(f"new {widget}(this)")
        check(f"radio/checkbox/switch {widget} hanya di helper ber-ID",
              count == 1)
    check("helper radio/check/switch generateViewId",
          main_java.count("View.generateViewId()") >= 3)
    check("onResume render bila data berubah",
          "accountsSignature" in main_java)
    check("reload merge seobjek (ghost toggle)",
          "copyPersistedFrom" in store)
    check("onTrimMemory memakai isTabProtected",
          re.search(r"onTrimMemory.*?isTabProtected\(id\)",
                    main_java, re.S) is not None)
    check("proteksi mencakup warm-up + approve-all sisa",
          "warmRemaining" in main_java
          and "approveRemaining" in main_java
          and "remainingIds()" in main_java)
    check("approve-all Stop dicek di poll",
          main_java.count("isStopRequested()") >= 4)
    check("klik Tinjau dihitung terpisah dari approved",
          "approveAllReviewClicks" in main_java)
    check("deadline approve-all cap keras",
          "approveAllHardDeadline" in main_java
          and "capDeadline" in main_java)
    check("layar PIN opaque",
          "lock.setBackgroundColor(opaque(pal.bg))" in main_java)

    # --- Berikutnya audit ---
    check("file chooser accept ekstensi dipetakan",
          "FileChooserParser.acceptMimes" in main_java)
    check("unduhan IS_PENDING",
          "MediaStore.Downloads.IS_PENDING" in main_java)
    check("dialog unduhan tidak di atas lock screen",
          main_java.count("terkunci — unduhan ditolak") >= 2)
    check("pending-open tidak mencuri layar",
          "screen != Screen.TEAM && screen != Screen.BROWSER"
          in main_java)
    check("akun tidur dibuka ke lastUrl",
          "LinkPolicy.startUrl(a.lastUrl, HOME_URL)" in main_java)
    check("cap akun bukan 50 tersembunyi",
          "accounts.size() < 500" in store)

    # --- Tombol kembali + dialog ---
    check("back dari Web ke HUB (BackPolicy)",
          "BackPolicy" in main_java)
    check("meta-data disabled tidak disentuh",
          'android:value="disabled"' in manifest)

    # --- Bug HP v4.3.1 (panel/guard/composer) ---
    floating = read("app/src/main/java/id/jek/museng/FloatingService.java")
    check("panel clamp di atas nav+keyboard (PanelLayoutPolicy)",
          "PanelLayoutPolicy.clampY" in floating
          and "panelNavReserve" in floating
          and "SOFT_INPUT_ADJUST_RESIZE" in floating
          and "watchPanelInsets" in floating)
    check("panel bisa digeser + posisi tersimpan",
          "makePanelDraggable" in floating
          and "setPanelPos" in floating and "setPanelPos" in store)
    check("guard OFF warna peringatan panel+HUB+dialog",
          "guardWarning" in floating and "guardWarning" in main_java
          and "switchRowConfirmOff" in main_java)
    check("matikan guard wajib konfirmasi",
          "guardNeedsConfirm" in floating
          and "guardNeedsConfirm" in main_java
          and "confirmGuardOffAll" in main_java)
    check("IME target animasi+cache anti-flicker WebView/panel",
          "ImeInsetsWatcher.attach" in main_java
          and "ImeInsetsWatcher.attach" in floating
          and "insetsChanged" in main_java)
    check("composer Tim dipin di luar scroll + IME root",
          "teamComposerBar(room)" in main_java
          and "rootBottomPadding" in main_java
          and "bottomNavVisible" in main_java)

    # --- Celah v4.3.2 -> v4.3.3 ---
    check("WebView minHeight + chrome sembunyi keyboard",
          "MIN_WEB_HEIGHT_DP" in main_java
          and "webChromeVisible" in main_java
          and "browserDock" in main_java
          and "browserDockHandle" in main_java)
    check("dedupe insets semua sisi bars",
          "insetsSignature" in main_java
          and "insetsChanged" in main_java
          and "lastBarsBottomPx" not in main_java)
    check("rotasi clamp bubble+panel",
          "onConfigurationChanged" in floating
          and "clampBubble()" in floating
          and "relayoutPanel()" in floating)
    check("bubble cadangan bottom nav",
          "panelNavReserve(), 0" in floating)
    check("lebar panel density float",
          "panelWidthDp" in floating
          and "densityDpi / 160" not in floating)
    check("guardConfirmAt nol saat panel tutup",
          "guardConfirmAt = 0;" in floating.split(
              "private void closePanel()")[1][:400])
    check("label guard in-place tanpa rebuild panel",
          "refreshQuickButton" in floating
          and floating.split("private View automationQuick()")[1]
              .split("private String autoLabel()")[0]
              .count("togglePanel") == 2)
    check("strip Siap jujur tanpa grid sehat",
          "HubPolicy.strip" in main_java
          and "Semua akun sehat" not in main_java
          and "Grid 6 metrik" not in main_java)
    check("draf+fokus composer Tim selamat render",
          "teamDraft" in main_java
          and "teamComposerFocused" in main_java
          and "fullScroll" in main_java)
    # --- Insets ketat v4.3.4 (crash OEM query IME maksimum) ---
    insets_files = collect_insets_files()
    check("insets: API terlarang absen total + helper tunggal",
          scan_insets(insets_files) == [])
    check("insets: fixture listener mentah ditolak gate",
          scan_insets({HELPER: "ok",
                       "app/src/main/java/id/jek/museng/Nakal.java":
                       "ViewCompat.setOnApplyWindowInsetsListener"
                       "(v, l); insets.getInsets(1);"})
          != [])
    check("insets: fixture API terlarang ditolak gate",
          scan_insets({"app/src/main/java/id/jek/museng/Nakal.java":
                       "x." + BANNED_INSETS_API + "(1)"}) != [])
    check("manifest adjustResize tepat satu",
          manifest.count('android:windowSoftInputMode="adjustResize"')
          == 1
          and manifest.count("windowSoftInputMode") == 1)
    watcher = read(HELPER)
    check("watcher upperBound+cache window+settle 160ms",
          "getUpperBound" in watcher
          and "cacheByWindow" in watcher
          and "SETTLE_MS" in watcher
          and "settleCorrection" in watcher)
    build_manual = read("build-manual.sh")
    check("keystore hilang gagal keras",
          "ALLOW_NEW_KEYSTORE" in build_manual
          and "keystore" in build_manual
          and "exit 1" in build_manual)
    run_all = read("tests/run-all.sh")
    check("gate signer tunggal + zipalign + fixture manifest",
          "jumlah signer" in run_all and "zipalign" in run_all
          and "test_manifest_policy.py" in run_all)


    # --- Gate v1.0.0: cache/cap/accordion/parked/update repo ---
    java_files = {}
    for dirpath, _dirs, names in os.walk(
            os.path.join(ROOT, "app/src/main/java")):
        for name in names:
            if name.endswith(".java"):
                full = os.path.join(dirpath, name)
                java_files[os.path.relpath(full, ROOT)] = read(
                    os.path.relpath(full, ROOT))
    check("cache otomatis: tanpa deleteAllData/removeAllCookies/"
          "deleteProfile di luar logout/hapus/restore",
          scan_destructive_cache(java_files) == [])
    check("cache: fixture jalur otomatis destruktif ditolak",
          scan_destructive_cache({MAIN:
              "class X {\n"
              "    void maybeAutoCleanCache() {\n"
              "        if (CachePolicy.shouldClean(1, 0))\n"
              "            cm.removeAllCookies(null);\n"
              "    }\n}"}) != [])
    check("cache: fixture bersih + logout sah lolos",
          scan_destructive_cache({MAIN:
              "class X {\n"
              "    void maybeAutoCleanCache() {\n"
              "        if (CachePolicy.shouldClean(1, 0))\n"
              "            wv.clearCache(true);\n"
              "    }\n"
              "    void logoutAccount() {\n"
              "        cm.removeAllCookies(null);\n"
              "    }\n}"}) == [])
    check("wiring CachePolicy di MainActivity",
          "CachePolicy." in main_java)
    check("cap adaptif: setMaxWarmTabs hanya Setelan/impor",
          scan_set_max_warm(java_files) == [])
    check("cap: fixture cap adaptif menulis preset ditolak",
          scan_set_max_warm({MAIN:
              "class X {\n"
              "    int effectiveWarmCap() {\n"
              "        int cap = AdaptiveCapPolicy"
              ".effectiveCap(8, 3, true);\n"
              "        store.setMaxWarmTabs(cap);\n"
              "        return cap;\n"
              "    }\n}"}) != [])
    check("cap: fixture Setelan + impor sah lolos",
          scan_set_max_warm({MAIN:
              "class X {\n"
              "    View renderSettings() {\n"
              "        store.setMaxWarmTabs(3);\n"
              "        return null;\n"
              "    }\n"
              "    void importBackupJson() {\n"
              "        setMaxWarmTabs(3);\n"
              "    }\n}"}) == [])
    check("wiring AdaptiveCapPolicy di MainActivity",
          "AdaptiveCapPolicy." in main_java)
    check("wiring SettingsAccordionPolicy di MainActivity",
          "SettingsAccordionPolicy." in main_java)
    check("bridge parked heartbeat 15s + tanpa body innerText",
          scan_bridge_parked(bridge) == [])
    check("bridge: fixture parked bersih lolos",
          scan_bridge_parked(
              "var PARKED_HEARTBEAT_MS = 15000;"
              " function scanParked() { post('state', {}); }"
              " function scan() { if (parked) { scanParked();"
              " return; } scanState(cfg); }"
              " function scanState(cfg) { var t ="
              " document.body.innerText; }") == [])
    check("bridge: fixture parked membaca body ditolak",
          scan_bridge_parked(
              "var PARKED_HEARTBEAT_MS = 6000;"
              " function scanParked() { var t ="
              " document.body.innerText; }") != [])
    readme = read("README.md")
    check("update repo konstanta MyMuses-v1",
          scan_update_repo(main_java, readme) == [])
    check("update: fixture repo lama ditolak, baru lolos",
          scan_update_repo(
              '"https://api.github.com/repos/"'
              ' + "zakaria-11/MyMuses/releases/latest"',
              "zakaria-11/MyMuses") != []
          and scan_update_repo(
              '"https://api.github.com/repos/"'
              ' + "zakaria-11/MyMuses-v1/releases/latest"',
              "zakaria-11/MyMuses-v1") == [])


    # --- Fase 1 v1.1.0 ---
    check("floor 1010 1.2.3 + versi 1011/1.2.4",
          read("tests/version-floor.txt").strip().endswith("1010 1.2.3")
          and "CODE = 1011" in read(
              "app/src/main/java/id/jek/museng/AppVersion.java"))
    from manifest_policy import check_version_monotonic
    check("fixture versi 1001/1.0.0 merah (name diam)",
          check_version_monotonic(1001, "1.0.0", 1000, "1.0.0")
          != [])
    check("rekursi method UI nol",
          scan_recursion_ui(java_files) == [])
    check("fixture rekursi applyBarColors merah",
          scan_recursion_ui({MAIN:
              "class X {\n void applyBarColors() {"
              " applyBarColors(); }\n}"}) != [])
    check("multi-upload wiring lengkap",
          "EXTRA_ALLOW_MULTIPLE" in main_java
          and "ACTION_OPEN_DOCUMENT" in main_java
          and "getClipData()" in main_java
          and main_java.count("fileChooserCallback = null") >= 3)
    check("draf prompt panel selamat tutup-buka/rotasi",
          "panelPromptDraft" in floating
          and "panelPromptInput" in floating
          and "teamDraft" in main_java)
    check("PIN/dialog anti-alpha: lock opaque, dialog helper buram",
          "lock.setBackgroundColor(opaque(pal.bg))" in main_java
          and "dialogScroll" in main_java
          and "opaque(pal.surface)" in main_java)
    check("clampBubble pakai panelImeBottom",
          "panelNavReserve(), panelImeBottom" in floating)
    check("radio/checkbox/switch semua file hanya helper",
          scan_radio_all(java_files) == [])
    check("fixture radio liar merah",
          scan_radio_all({"app/src/main/java/id/jek/museng/X.java":
              "new MaterialRadioButton(c); new MaterialRadioButton(c);"})
          != [])
    check("CardLayout 3 overload addView + super -1",
          main_java.count("public void addView(View child") == 3
          and "super.addView(inner, -1," in main_java)
    check("meta-data XML wajib value",
          scan_metadata(manifest) == [])
    check("fixture meta-data tanpa value merah",
          scan_metadata('<meta-data android:name="x" />') != [])
    watcher_text = read(HELPER)
    onprog = watcher_text.split("onProgress")[1][:400] \
        if "onProgress" in watcher_text else ""
    check("flicker: onProgress tidak emit target",
          "listener" not in onprog and "emit" not in onprog)
    check("wiring guard/back/proxy/approval titik pasang",
          "switchRowConfirmOff" in main_java
          and "BackPolicy" in main_java
          and "ensureProxyForBackground(" in main_java
          and "team.addApproval(" in main_java)
    check("run-all auto-discover tes JVM",
          "ls tests/*Test.java" in run_all)
    check("animator hanya Anim.java + tanpa indeterminate/blur",
          scan_animator(java_files) == [])
    check("fixture animator liar merah",
          scan_animator({MAIN: "v.animate().alpha(0f);"
              " x.setIndeterminate(true);"})
          != [])
    check("showAccountMenu kode mati dibuang",
          "showAccountMenu" not in main_java)
    check("Anim pause/cancel wiring",
          "pauseAll" in read(
              "app/src/main/java/id/jek/museng/Anim.java"))
    main_code = strip_code(main_java)
    floating_code = strip_code(floating)
    check("wiring panggilan nyata back/guard/anim (bukan komentar)",
          "BackPolicy.decide(" in main_code
          and "anim.pauseAll()" in main_code
          and "anim.pauseAll()" in floating_code
          and "confirmGuardOffAll(" in main_code)
    check("dedupe approvals.add hanya TeamData internal",
          all("approvals.add" not in strip_code(t)
              for path, t in java_files.items()
              if not path.endswith("/TeamData.java")))

    bridge = read("app/src/main/assets/bridge.js")
    floating_text = read(
        "app/src/main/java/id/jek/museng/FloatingService.java")
    check("approval permukaan hapus pipeline tetap",
          "Approval Izin" not in main_java
          and "+ Minta izin" not in main_java
          and "showApprovalDialog" not in main_java
          and "approvalCard" not in main_java
          and main_java.count("team.addApproval(") >= 3
          and "auto_blocked_sensitive" in main_java
          and "finishApproveAll" in main_java
          and "logWebPermission" in main_java)
    check("diskusi ekstraksi berlapis + fallback + penyelamatan",
          "main-prose" in bridge and "bodyTailReply" in bridge
          and "lastReplySource" in bridge
          and "composerDraftKind" in bridge
          and "rescueReplyFromTranscript" in main_java
          and "__musengExtractTranscript" in main_java
          and "showDiscussionDraftDialog" in main_java)
    check("fixture tamper hapus fallback diskusi merah",
          "bodyTailReply" not in bridge.replace(
              "bodyTailReply", "bodyTailGone"))
    check("web chrome vektor dock skeleton tanpa glyph mungil",
          "browserMenuAction" in main_java
          and "browserDock" in main_java
          and "webSkeleton" in main_java
          and "Menunggu proxy" in main_java
          and "⌂ HUB" not in main_java
          and "profil terisolasi" not in main_java
          and "setOnApplyWindowInsetsListener" not in main_java)
    check("panel ringkas bubble 52 otomasi 1 baris",
          "panelCapPx" in floating_text
          and "BUBBLE_SIZE_DP" in floating_text
          and "panelAutomationExpanded" in floating_text
          and "if (!panelAutomationExpanded) return col;"
              in floating_text
          and '"Buka"' not in floating_text)
    # --- Scroll Web v1.1.1 ---
    check("scroll Web: CONSUMED+overlay pasif+disallow+CSS",
          scan_web_scroll(main_java, watcher_text, bridge) == [])
    check("scroll: fixture overlay mengonsumsi ditolak",
          scan_web_scroll(
              main_java.replace(
                  "WebScrollPolicy.overlayConsumesTouch(false)",
                  "true"),
              watcher_text, bridge) != [])
    check("scroll: fixture insets tidak CONSUMED ditolak",
          scan_web_scroll(
              main_java,
              watcher_text.replace(
                  "WindowInsetsCompat.CONSUMED", "insets"),
              bridge) != [])
    check("scroll: fixture CSS pan-y hilang ditolak",
          scan_web_scroll(
              main_java, watcher_text,
              bridge.replace("touch-action:pan-y", "touch-action:auto"))
          != [])
    # --- v1.1.2 ghosting/kartu/web/menara ---
    tower_text = read("app/src/main/java/id/jek/museng/TowerMiniView.java")
    ui_text = read("app/src/main/java/id/jek/museng/Ui.java")
    check("ghosting: scrollPage+card+Ui buram",
          "sv.setBackgroundColor(opaque(pal.bg))" in main_java
          and "setCardBackgroundColor(opaque(pal.surface))"
              in main_java
          and "setCardBackgroundColor(pal.surface)"
              not in main_java
          and "opaqueFill(fill)" in ui_text
          and "teamScrollY = teamScroll.getScrollY()" in main_java)
    check("ghosting fixture card mentah ditolak",
          "setCardBackgroundColor(pal.surface)" in main_java.replace(
              "setCardBackgroundColor(opaque(pal.surface))",
              "setCardBackgroundColor(pal.surface)"))
    check("kartu Tim per ruangan lazy toggle",
          "TeamCardPolicy.toggle(" in main_java
          and "Supplier<View> body" in main_java
          and "roomPolls" in main_java
          and "guardOffCount()" in main_java)
    check("web load/auth/dock scrim generasi",
          "WebLoadPolicy.decide(" in main_java
          and "AuthStatePolicy.next(" in main_java
          and "browserDockScrim" in main_java
          and "dockGeneration" in main_java
          and "SheetStatePolicy.shouldHide" in main_java
          and "menuScroll.setElevation(0)" in main_java)
    check("web fixture skeleton reload ditolak",
          "WebLoadPolicy.skeletonVisible" not in main_java.replace(
              "WebLoadPolicy.skeletonVisible", "skeletonSelalu"))
    check("menara tier label pulse heartbeat",
          "TowerLayoutPolicy.layout(" in tower_text
          and "setPulse" not in tower_text
          and "registerPulse" in tower_text
          and "Math.max(4" not in tower_text)
    check("menara fixture max4 ditolak",
          "Math.max(4" in tower_text.replace(
              "TowerLayoutPolicy.layout(", "Math.max(4, layout("))
    # --- v1.1.3 Web full-bleed satu gelembung ---
    def scan_fullbleed(src):
        bad = []
        for token in ("Chrome atas satu baris", "Toolbar 5 tombol",
                      "showBrowserMenu", "pill URL"):
            if token in src:
                bad.append(token)
        for label in ("HUB", "Mundur", "Maju", "Muat ulang",
                      "Prompt cepat", "Otomasi akun ini",
                      "Beranda Muse", "Cari di halaman",
                      "Lanjut di akun lain (handoff)",
                      "Broadcast prompt", "Salin URL",
                      "Buka halaman ini di browser", "Unduhan",
                      "Bersihkan cache akun ini", "Logout akun ini",
                      "Ganti"):
            if ('"' + label + '"') not in src:
                bad.append("hilang:" + label)
        for token in ("WebBubblePolicy.TARGET_DP",
                      "WebBubblePolicy.IDLE_FADE_MS",
                      "scheduleBubbleIdleFade",
                      "izin menunggu",
                      "screen != Screen.BROWSER"):
            if token not in src:
                bad.append("hilang:" + token)
        return bad
    check("full-bleed chrome absen fungsi menu utuh",
          scan_fullbleed(main_java) == [])
    check("full-bleed fixture chrome permanen ditolak",
          scan_fullbleed(main_java + " Toolbar 5 tombol") != [])
    # --- v1.1.4 dek kaca + menu Setelan saja ---
    def scan_deck(src):
        bad=[]
        for token in ("DeckPolicy.PEEK_DP","wiggleStart","wiggleStop",
                      "DeckPolicy.HIGHLIGHT","deckHapticTick",
                      '"Setelan"','"Kelola akun"',
                      '"Reset posisi gelembung"','"Setelan app"',
                      "store.deckHaptics()","store.glassHemat()",
                      "store.keepScreenOn()"):
            if token not in src: bad.append(token)
        seg = src.split("private void styleBottomNav",1)[-1].split("private void revealDeck",1)[0] if "private void styleBottomNav" in src else src
        if "pal.accent" in seg or "pal.surfaceAlt" in seg:
            bad.append("highlight biru")
        if "setItemActiveIndicatorColor(\n                ColorStateList.valueOf(pal.surfaceAlt))" in src:
            bad.append("indicator lama")
        return bad
    check("dek kaca hide wiggle highlight hilang", scan_deck(main_java)==[])
    check("dek fixture highlight biru ditolak",
          scan_deck(main_java.replace("new int[]{pal.text, pal.muted}","new int[]{pal.accent, pal.muted}",1))!=[])
    check("dek fixture fungsi Setelan hilang ditolak",
          scan_deck(main_java.replace('"Reset posisi gelembung"','"Lain"'))!=[])
    check("full-bleed fixture fungsi hilang ditolak",
          scan_fullbleed(main_java.replace(
              '"Unduhan"', '"Lainnya"')) != [])
    # --- v1.1.5 transisi/skeleton/sheet/gelembung/chip ---
    anim_text = read("app/src/main/java/id/jek/museng/Anim.java")
    def scan_v115(src, anim):
        bad=[]
        seg=anim.split("boolean enterScreen",1)[-1].split("int generation",1)[0] if "boolean enterScreen" in anim else ""
        if "setAlpha(0f)" in seg: bad.append("enter alpha0")
        for t in ("ENTER_ALPHA_MIN","ENTER_TRANSLATION_DP"):
            if t in anim: bad.append("transisi alpha/geser "+t)
        for t in ("root.setBackgroundColor(opaque(pal.bg))",
                  "content.setBackgroundColor(opaque(pal.bg))",
                  "webSwitchAccountId","onPageCommitVisible",
                  "WebLoadPolicy.sheetHeightDp","Fungsi Web akun aktif",
                  "actionGrid","webBubbleLastTouchMs",
                  "WebBubblePolicy.renderAlpha",
                  "ChipLayoutPolicy.label(f)"):
            if t not in src: bad.append(t)
        if "menuW, ViewGroup.LayoutParams.WRAP_CONTENT" in src:
            bad.append("sheet WRAP mentah")
        return bad
    check("v115 lima kelas terkunci", scan_v115(main_java, anim_text)==[])
    check("v115 fixture enter alpha0 ditolak",
          scan_v115(main_java, anim_text+" ENTER_ALPHA_MIN")!=[])
    check("v115 fixture sheet WRAP ditolak",
          scan_v115(main_java.replace("WebLoadPolicy.sheetHeightDp(screenDp)","0")+" menuW, ViewGroup.LayoutParams.WRAP_CONTENT", anim_text)!=[])
    # --- v1.2.0 anti-ghosting semua scroll + interface ---
    float_text = read("app/src/main/java/id/jek/museng/FloatingService.java")
    def scan_v120(src, anim, flt):
        bad=[]
        if "setAlpha(0f)" in anim: bad.append("anim alpha0")
        if "anim.animateIn(row" in src: bad.append("bind entrance")
        for line in src.splitlines():
            if ("new android.widget.HorizontalScrollView" in line or "new RecyclerView(this)" in line or "new android.widget.ScrollView" in line) and "opaqueScroll" not in line:
                bad.append("scroll telanjang: "+line.strip()[:60])
        for t in ("opaqueScroll","rootFrame.setBackgroundColor(opaque(pal.bg))",
                  "menu.setBackgroundColor(opaque(pal.surface))",
                  "identityBar()","perlu perhatian"):
            if t not in src: bad.append(t)
        if flt.count("Ui.opaqueFill(pal.surface)") < 3: bad.append("panel scroll buram")
        return bad
    check("v120 scroll buram interface", scan_v120(main_java, anim_text, float_text)==[])
    check("v120 fixture scroll telanjang ditolak",
          scan_v120(main_java+"\nnew RecyclerView(this);", anim_text, float_text)!=[])
    check("v120 fixture alpha0 ditolak",
          scan_v120(main_java, anim_text+" setAlpha(0f)", float_text)!=[])
    ui_text = read("app/src/main/java/id/jek/museng/Ui.java")
    def scan_design(src, ui):
        bad=[]
        for t in ("Ui.gradient","akun perlu perhatian","identityColor","Ui.tint(pal.surface","Pusat pemantauan akun","Cari akun","identityBar()",
                  # Grid metrik prototipe 2 kolom 6 kartu + verdict
                  "metricGrid(strip, c, automationCount, proxyCount)",
                  "metricCard(\"Akun aktif\"","metricCard(\"Sesi hangat\"",
                  "metricCard(\"Otomasi\"","metricCard(\"Perlu login\"",
                  "metricCard(\"Unduhan\"","metricCard(\"Proxy\"",
                  "cards.length; i += 2","LinearProgressIndicator bar",
                  "verdictChip(\"Sehat ","verdictChip(\"Perhatian ",
                  "verdictChip(\"Kritis ","terakhir dicek ","\"Perbaiki\"",
                  "Ui.tint(pal.surface, pal.muted, 0.18f)",
                  # Identity bar Tim/Prompt + Ganti, Web full-bleed deviasi
                  "Ganti ›"):
            if t not in src: bad.append(t)
        if "Metrik: akun aktif" in src: bad.append("metrik satu baris lama")
        if src.count("identityBar()") < 4: bad.append("identity bar Tim/Prompt")
        for t in ("fonts/PlusJakartaSans.ttf","fonts/JetBrainsMono.ttf",
                  "uiFont(Context ctx","monoFont(Context ctx","monoLabel",
                  "Typeface.DEFAULT","Typeface.MONOSPACE"):
            if t not in ui: bad.append("font "+t)
        for f in ("app/src/main/assets/fonts/PlusJakartaSans.ttf",
                  "app/src/main/assets/fonts/JetBrainsMono.ttf",
                  "app/src/main/assets/fonts/PlusJakartaSans-OFL.txt",
                  "app/src/main/assets/fonts/JetBrainsMono-OFL.txt"):
            if not os.path.exists(f): bad.append("asset "+f)
        return bad
    check("v120 design prototipe grid font verdict identity",
          scan_design(main_java, ui_text)==[])
    check("v120 fixture grid hilang ditolak",
          scan_design(main_java.replace("metricGrid(strip","metricSatuBaris(strip"), ui_text)!=[])
    check("v120 fixture font hilang ditolak",
          scan_design(main_java, ui_text.replace("PlusJakartaSans.ttf","FontLain.ttf"))!=[])
    check("v120 fixture design polos ditolak", scan_design(main_java.replace("Ui.gradient","Ui.rounded"), ui_text)!=[])
    # --- v1.2.1 sheet ringkas 6 + tint opak penuh ---
    tower_text = read("app/src/main/java/id/jek/museng/TowerMiniView.java")
    def scan_v121(src, ui, tower, flt):
        bad=[]
        for t in ('"Ganti", "Auto", "Prompt"','"Muat", "Mode", "Setelan"',
                  "ringAvatar(a, 32)","ringAvatar(acc, 32)",
                  "Ui.dp(this, 72), Ui.dp(this, 48)",
                  "pal.border, 28, this","menuScroll.setElevation(0)",
                  "sheetContentDp","Fungsi Web akun aktif",
                  '"HUB", "Kelola akun"','"Reset posisi gelembung"',
                  '"Logout akun ini"',"Getaran dek","Kaca hemat",
                  "Tahan layar menyala"):
            if t not in src: bad.append(t)
        seg = src.split("String[] actions = {",1)[-1].split("};",1)[0] if "String[] actions = {" in src else ""
        if seg.count('"') != 12: bad.append("sheet item bukan 6")
        if "int a = 255;" not in ui: bad.append("palette opak")
        for token in ("chip.setAlpha","ripple(0x00000000",
                      "setBackgroundColor(pal.",
                      "ColorStateList.valueOf(pal.surfaceAlt)",
                      "sw.setAlpha"):
            if token in src: bad.append("alpha scroll: "+token)
        if "(a << 24)" in tower: bad.append("tower alpha paint")
        if "Ui.tint(Ui.opaqueFill(pal.surfaceAlt)" not in tower:
            bad.append("tower campur opak")
        if "ColorStateList.valueOf(pal.surfaceAlt)" in flt:
            bad.append("panel tint alpha")
        return bad
    check("v121 sheet6 geometri tint opak",
          scan_v121(main_java, ui_text, tower_text, float_text)==[])
    check("v121 fixture sheet item ketujuh ditolak",
          scan_v121(main_java.replace('"Muat", "Mode", "Setelan"',
              '"Muat", "Mode", "Setelan", "Logout"'),
              ui_text, tower_text, float_text)!=[])
    check("v121 fixture tint alpha ditolak",
          scan_v121(main_java+" chip.setAlpha(0.45f)",
              ui_text, tower_text, float_text)!=[])
    check("v121 fixture palette translusen ditolak",
          scan_v121(main_java, ui_text.replace("int a = 255;",
              "int a = alphaPercent * 255 / 100;"),
              tower_text, float_text)!=[])

    # --- v1.2.2 akar ghosting ---
    def scan_v122(src, anim, ui, flt):
        bad=[]
        for t in ("rootFrame.setBackgroundColor(opaque(pal.bg))",
                  "Wallpaper hanya pratinjau","renderAfterScrollIdle",
                  "pageScrollY","setHorizontalFadingEdgeEnabled(false)","SheetStatePolicy.shouldShow",
                  "b.setStateListAnimator(null)","setUseCompatPadding(false)"):
            if t not in src: bad.append(t)
        for token in ("anim.enterScreen","new RecyclerView","HubPanelAdapter",
                      "attach(rootFrame, wallpaperView","GLASS_ALPHA",
                      "Transparansi UI di atas wallpaper","Blur wallpaper",
                      "setHorizontalFadingEdgeEnabled(true)",
                      "anim.countUp"):
            if token in src: bad.append("ghost "+token)
        if "ENTER_ALPHA_MIN" in anim: bad.append("enter alpha")
        if "new RippleDrawable" in ui: bad.append("ripple transparan")
        import re as _re
        if _re.search(r"setElevation\(Ui\.dp", src+flt): bad.append("elevasi shadow")
        if "glass.setColor((alpha" in src: bad.append("dek translusen")
        return bad
    check("v122 akar ghosting terkunci", scan_v122(main_java, anim_text, ui_text, float_text)==[])
    check("v122 fixture transisi alpha ditolak", scan_v122(main_java+" anim.enterScreen(v,s,1);", anim_text, ui_text, float_text)!=[])
    check("v122 fixture wallpaper root ditolak", scan_v122(main_java+" attach(rootFrame, wallpaperView, lp);", anim_text, ui_text, float_text)!=[])
    check("v122 fixture accordion animasi layout ditolak", scan_v122(main_java+" anim.enterScreen(v,s,0);", anim_text, ui_text, float_text)!=[])
    check("v122 fixture elevasi ditolak", scan_v122(main_java+" v.setElevation(Ui.dp(this, 8));", anim_text, ui_text, float_text)!=[])
    # --- v1.2.3 design ruang: connected list, pill, tonal ---
    def scan_v123(src):
        bad=[]
        for t in ("connected list ruang: surface polos",
                  "header.setMinimumHeight(Ui.dp(this, 56))",
                  "hlp.topMargin = Ui.dp(this, 2)",
                  "b.setCornerRadius(Ui.dp(this, 24)); b.setTextSize(14)",
                  "setRadius(Ui.dp(MainActivity.this, 16))",
                  "Ui.tint(pal.surface, pal.accent, 0.12f)"):
            if t not in src: bad.append(t)
        if "Ui.tint(pal.surface, Ui.AVATAR_COLORS" in src: bad.append("tint acak setelan")
        if "pal.accent, 0.35f" in src: bad.append("hero tint keras")
        return bad
    check("v123 design ruang terkunci", scan_v123(main_java)==[])
    check("v123 fixture tint acak ditolak", scan_v123(main_java+" Ui.tint(pal.surface, Ui.AVATAR_COLORS[0],0.18f)")!=[])
    check("v123 fixture hero keras ditolak", scan_v123(main_java+" pal.accent, 0.35f")!=[])
    # --- v1.2.4 sheet diam + skeleton + gelembung kecil ---
    def scan_v124(src):
        bad=[]
        for t in ("SheetStatePolicy.shouldShow","SheetStatePolicy.shouldHide",
                  "restoreDock","skeletonTimeoutIsError",
                  "guardToastAllowed","transientHeld"):
            if t not in src: bad.append(t)
        if "anim.slideFadeOut(dock" in src: bad.append("sheet animasi keluar kedip")
        if "SIZE_DP = 52" in read("app/src/main/java/id/jek/museng/WebBubblePolicy.java"):
            bad.append("gelembung besar 52")
        return bad
    check("v124 sheet diam terkunci", scan_v124(main_java)==[])
    check("v124 fixture sheet kedip ditolak", scan_v124(main_java+" anim.slideFadeOut(dock,32,r);")!=[])
    failed = [n for n, ok in CHECKS if not ok]
    for name, ok in CHECKS:
        print(("OK " if ok else "FAIL ") + name)
    if failed:
        print(f"CHECK_REGRESSIONS_FAILED {len(failed)}")
        return 1
    print(f"CHECK_REGRESSIONS_OK {len(CHECKS)} checks")
    return 0


if __name__ == "__main__":
    sys.exit(main())

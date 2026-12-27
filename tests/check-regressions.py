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



def main():
    main_java = read(MAIN)
    bridge = read(BRIDGE)
    store = read("app/src/main/java/id/jek/museng/Store.java")
    team = read("app/src/main/java/id/jek/museng/TeamData.java")
    manifest = read("app/src/main/AndroidManifest.xml")

    # --- Audit keamanan v4.3.0 ---
    check("HIGH intent: token internal diverifikasi",
          "InternalIntentAuth" in main_java
          and "intentInjectionBlocked" in main_java)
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
          and main_java.count("team.addApproval(") >= 4)
    check("approval: migrasi dedupe+kedaluwarsa saat load",
          "migrateApprovals" in team)
    check("approval: tombol Hapus + Bersihkan semua",
          '"Hapus"' in main_java and '"Bersihkan semua"' in main_java)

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
          and "browserRail" in main_java
          and "browserUrlRow" in main_java)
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
          and "togglePanel" not in floating.split(
              "private View automationQuick()")[1].split(
              "private String autoLabel()")[0])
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

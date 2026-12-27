package id.jek.museng;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.spec.KeySpec;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Local persistence: account list, quick prompts, settings.
 *  Login sessions themselves live in each WebView profile, never here. */
public final class Store {

    public static final class Account {
        public String id;
        public String name;
        public String note = "";
        public int color;
        public boolean pinned;
        public boolean desktopUa;
        // Per-account automation (each session decides for itself).
        public boolean autoApprove;
        public String autoApproveMode = "once";   // once | always
        public String autoChoiceMode = "off";     // off | safe | aggressive
        public boolean autoContinue;
        public boolean autoRetry;
        public boolean guardSensitive = true;
        // Izin browser/situs otomatis: ask | muse | deny (v4.2.0).
        public String webPermissionMode = "ask";
        public boolean keepAwake;
        // Manual proxy for this account (applied while it is the active tab).
        public boolean proxyEnabled;
        public String proxyScheme = "http"; // http | socks5
        public String proxyHost = "";
        public int proxyPort = 0;
        public long createdAt;
        public long lastActiveAt;
        // Runtime-only status (not persisted as truth, just a hint).
        public String authState = "unknown"; // authenticated | logged_out | unknown
        public String botState = "idle";     // idle | working | needs_auth
        public String lastUrl = "";

        public String profileName() { return "acct_" + id; }

        JSONObject toJson() throws Exception {
            JSONObject o = new JSONObject();
            o.put("id", id);
            o.put("name", name);
            o.put("note", note);
            o.put("color", color);
            o.put("pinned", pinned);
            o.put("desktopUa", desktopUa);
            o.put("autoApprove", autoApprove);
            o.put("autoApproveMode", autoApproveMode);
            o.put("autoChoiceMode", autoChoiceMode);
            o.put("autoContinue", autoContinue);
            o.put("autoRetry", autoRetry);
            o.put("guardSensitive", guardSensitive);
            o.put("webPermissionMode", webPermissionMode);
            o.put("keepAwake", keepAwake);
            o.put("proxyEnabled", proxyEnabled);
            o.put("proxyScheme", proxyScheme);
            o.put("proxyHost", proxyHost);
            o.put("proxyPort", proxyPort);
            o.put("createdAt", createdAt);
            o.put("lastActiveAt", lastActiveAt);
            o.put("authState", authState);
            o.put("lastUrl", lastUrl);
            return o;
        }

        static Account fromJson(JSONObject o) {
            Account a = new Account();
            a.id = cap(o.optString("id",
                    UUID.randomUUID().toString().replace("-", "")), 80);
            if (a.id.isEmpty()) {
                a.id = UUID.randomUUID().toString().replace("-", "");
            }
            a.name = cap(o.optString("name", "Akun"), 80);
            a.note = cap(o.optString("note", ""), 200);
            a.color = o.optInt("color", 0xFF0F766E);
            a.pinned = o.optBoolean("pinned", false);
            a.desktopUa = o.optBoolean("desktopUa", false);
            a.autoApprove = o.optBoolean("autoApprove", false);
            a.autoApproveMode = "always".equals(o.optString("autoApproveMode", "once"))
                    ? "always" : "once";
            String choice = o.optString("autoChoiceMode", "off");
            a.autoChoiceMode = ("safe".equals(choice)
                    || "aggressive".equals(choice)) ? choice : "off";
            a.autoContinue = o.optBoolean("autoContinue", false);
            a.autoRetry = o.optBoolean("autoRetry", false);
            a.guardSensitive = o.optBoolean("guardSensitive", true);
            a.webPermissionMode = WebPermissionPolicy.normalizeMode(
                    o.optString("webPermissionMode", "ask"));
            a.keepAwake = o.optBoolean("keepAwake", false);
            a.proxyEnabled = o.optBoolean("proxyEnabled", false);
            a.proxyScheme = "socks5".equals(o.optString("proxyScheme", "http"))
                    ? "socks5" : "http";
            a.proxyHost = cap(o.optString("proxyHost", ""), 253);
            a.proxyPort = clamp(o.optInt("proxyPort", 0), 0, 65535);
            a.createdAt = o.optLong("createdAt", System.currentTimeMillis());
            a.lastActiveAt = o.optLong("lastActiveAt", 0);
            String auth = o.optString("authState", "unknown");
            a.authState = ("authenticated".equals(auth)
                    || "logged_out".equals(auth)) ? auth : "unknown";
            // Only a plain muse.ai page may be restored as start URL.
            a.lastUrl = LinkPolicy.startUrl(
                    cap(o.optString("lastUrl", ""), 500), "");
            return a;
        }

        /**
         * Merge persisted fields into this live object (reload on
         * resume). Object identity is preserved so an open dialog
         * holding this Account keeps toggling the real store entry
         * instead of a detached copy (ghost toggle, audit v4.3.0).
         * Runtime botState/lastUrl survive unless the stored copy
         * carries a validated lastUrl and this one has none.
         */
        void copyPersistedFrom(Account other) {
            name = other.name;
            note = other.note;
            color = other.color;
            pinned = other.pinned;
            desktopUa = other.desktopUa;
            autoApprove = other.autoApprove;
            autoApproveMode = other.autoApproveMode;
            autoChoiceMode = other.autoChoiceMode;
            autoContinue = other.autoContinue;
            autoRetry = other.autoRetry;
            guardSensitive = other.guardSensitive;
            webPermissionMode = other.webPermissionMode;
            keepAwake = other.keepAwake;
            proxyEnabled = other.proxyEnabled;
            proxyScheme = other.proxyScheme;
            proxyHost = other.proxyHost;
            proxyPort = other.proxyPort;
            createdAt = other.createdAt;
            lastActiveAt = Math.max(lastActiveAt, other.lastActiveAt);
            if (!"unknown".equals(other.authState)) {
                authState = other.authState;
            }
            if ((lastUrl == null || lastUrl.isEmpty())
                    && other.lastUrl != null && !other.lastUrl.isEmpty()) {
                lastUrl = other.lastUrl;
            }
        }
    }

    static String cap(String v, int max) {
        if (v == null) return "";
        return v.length() > max ? v.substring(0, max) : v;
    }

    static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }

    /** Hostname / IPv4 / IPv6 literal only: no scheme, path, userinfo,
     *  whitespace or port smuggled into the proxy host field (H7). */
    public static boolean isValidProxyHost(String host) {
        if (host == null) return false;
        String h = host.trim();
        if (h.isEmpty() || h.length() > 253) return false;
        if (h.contains("://") || h.contains("/") || h.contains("@")
                || h.contains(" ") || h.contains("\t")) return false;
        if (h.startsWith("[") && h.endsWith("]")) {
            return h.substring(1, h.length() - 1)
                    .matches("[0-9a-fA-F:]+");
        }
        if (h.contains(":")) return false;
        return h.matches("[A-Za-z0-9]([A-Za-z0-9-]*[A-Za-z0-9])?"
                + "(\\.[A-Za-z0-9]([A-Za-z0-9-]*[A-Za-z0-9])?)*");
    }

    public static final class Prompt {
        public String id;
        public String title;
        public String body;
        public String category = "Umum";

        JSONObject toJson() throws Exception {
            JSONObject o = new JSONObject();
            o.put("id", id); o.put("title", title); o.put("body", body);
            o.put("category", category);
            return o;
        }

        static Prompt fromJson(JSONObject o) {
            Prompt p = new Prompt();
            p.id = cap(o.optString("id", UUID.randomUUID().toString()), 80);
            p.title = cap(o.optString("title", "Prompt"), 120);
            p.body = cap(o.optString("body", ""), 8000);
            String cat = cap(o.optString("category", "Umum"), 40).trim();
            p.category = cat.isEmpty() ? "Umum" : cat;
            return p;
        }
    }

    private final SharedPreferences prefs;
    public final List<Account> accounts = new ArrayList<>();
    public final List<Prompt> prompts = new ArrayList<>();

    public Store(Context ctx) {
        prefs = ctx.getSharedPreferences("museng", Context.MODE_PRIVATE);
        load();
    }

    // ---- Getter prefs aman ClassCast (v4.0.3) ----
    // Data lama / hasil impor / versi lain bisa menyimpan tipe yang
    // berbeda untuk kunci yang sama (mis. themePreset sebagai String).
    // SharedPreferences.getInt/getBoolean/getString melempar
    // ClassCastException untuk itu, dan getter seperti themePreset()
    // dipanggil di baris-baris pertama onCreate: satu kunci rusak =
    // FC startup buta. Helper ini menangkapnya dan mengembalikan
    // default, jadi kunci rusak hanya kehilangan nilainya sendiri.
    private int safeInt(String key, int def) {
        try { return prefs.getInt(key, def); }
        catch (ClassCastException e) { return def; }
    }

    private long safeLong(String key, long def) {
        try { return prefs.getLong(key, def); }
        catch (ClassCastException e) { return def; }
    }

    private boolean safeBoolean(String key, boolean def) {
        try { return prefs.getBoolean(key, def); }
        catch (ClassCastException e) { return def; }
    }

    private String safeString(String key, String def) {
        try {
            String v = prefs.getString(key, def);
            return v == null ? def : v;
        } catch (ClassCastException e) { return def; }
    }

    /** Re-read accounts/prompts from prefs. MainActivity calls this
     *  on resume and the bubble before saving, so the two processes'
     *  views (same process, two Store instances) cannot desync and
     *  silently overwrite each other's toggles (H2). */
    public void reload() {
        load();
    }

    private void load() {
        // Preserve live Account objects by id across reloads (see
        // copyPersistedFrom); prompts are replaced wholesale.
        Map<String, Account> liveById = new HashMap<>();
        for (Account a : accounts) liveById.put(a.id, a);
        accounts.clear();
        prompts.clear();
        try {
            JSONArray arr = new JSONArray(safeString("accounts", "[]"));
            for (int i = 0; i < arr.length() && accounts.size() < 500; i++) {
                // Skip one broken item, keep the rest (M17).
                try {
                    JSONObject o = arr.optJSONObject(i);
                    if (o == null) continue;
                    Account parsed = Account.fromJson(o);
                    if (byId(parsed.id) != null) continue;
                    Account live = liveById.get(parsed.id);
                    Account a = live != null ? live : parsed;
                    if (live != null) live.copyPersistedFrom(parsed);
                    if (!o.has("autoApprove")) {
                        a.autoApprove = safeBoolean("autoApprove", false);
                        a.autoApproveMode = safeString("autoApproveMode", "once");
                        a.guardSensitive = safeBoolean("guardSensitive", true);
                    }
                    accounts.add(a);
                } catch (Exception ignored) { }
            }
        } catch (Exception ignored) { }
        try {
            JSONArray arr = new JSONArray(safeString("prompts", "[]"));
            for (int i = 0; i < arr.length() && prompts.size() < 200; i++) {
                try {
                    JSONObject o = arr.optJSONObject(i);
                    if (o != null) prompts.add(Prompt.fromJson(o));
                } catch (Exception ignored) { }
            }
        } catch (Exception ignored) { }
        if (prompts.isEmpty() && !safeBoolean("promptsSeeded", false)) {
            seedPrompts();
            prefs.edit().putBoolean("promptsSeeded", true).apply();
            savePrompts();
        }
    }

    private void seedPrompts() {
        addSeed("Lanjut langkah berikut",
                "Lanjutkan langsung dari progres terakhir. Kerjakan langkah berikutnya sampai selesai, lalu laporkan hasilnya singkat.");
        addSeed("Rangkum poin utama",
                "Rangkum isi di atas menjadi 3-5 poin inti dan langkah berikutnya.");
        addSeed("Review kode",
                "Review solusi atau kode berikut sebagai engineer senior. Sebutkan risiko prioritas tinggi dan perbaikan paling minimal:");
        addSeed("Rapikan tulisan",
                "Tulis ulang teks di bawah agar lebih jelas, natural, dan ringkas:");
    }

    private void addSeed(String title, String body) {
        Prompt p = new Prompt();
        p.id = UUID.randomUUID().toString();
        p.title = title;
        p.body = body;
        prompts.add(p);
    }

    public void saveAccounts() {
        try {
            JSONArray arr = new JSONArray();
            for (Account a : accounts) arr.put(a.toJson());
            prefs.edit().putString("accounts", arr.toString()).apply();
        } catch (Exception ignored) { }
    }

    public void savePrompts() {
        try {
            JSONArray arr = new JSONArray();
            for (Prompt p : prompts) arr.put(p.toJson());
            prefs.edit().putString("prompts", arr.toString()).apply();
        } catch (Exception ignored) { }
    }

    public Account byId(String id) {
        if (id == null) return null;
        for (Account a : accounts) if (a.id.equals(id)) return a;
        return null;
    }

    public Account addAccount(String name, String note, int color) {
        Account a = new Account();
        a.id = UUID.randomUUID().toString().replace("-", "");
        a.name = name;
        a.note = note == null ? "" : note;
        a.color = color;
        a.autoApprove = autoApprove();
        a.autoApproveMode = autoApproveMode();
        a.autoChoiceMode = defaultAutoChoiceMode();
        a.autoContinue = defaultAutoContinue();
        a.autoRetry = defaultAutoRetry();
        a.guardSensitive = guardSensitive();
        a.createdAt = System.currentTimeMillis();
        accounts.add(a);
        saveAccounts();
        return a;
    }

    // ---- Settings ----
    public boolean autoApprove() { return safeBoolean("autoApprove", false); }
    public void setAutoApprove(boolean v) { prefs.edit().putBoolean("autoApprove", v).apply(); }

    /** "once" (default, safest) or "always". */
    public String autoApproveMode() { return safeString("autoApproveMode", "once"); }
    public void setAutoApproveMode(String v) { prefs.edit().putString("autoApproveMode", v).apply(); }

    public boolean guardSensitive() { return safeBoolean("guardSensitive", true); }
    public void setGuardSensitive(boolean v) { prefs.edit().putBoolean("guardSensitive", v).apply(); }
    // Posisi panel/bubble melayang tersimpan (v4.3.2): -1 = belum
    // pernah digeser, pakai posisi bawaan relatif bubble.
    public int panelX() { return safeInt("panelX", -1); }
    public int panelY() { return safeInt("panelY", -1); }
    public void setPanelPos(int x, int y) {
        prefs.edit().putInt("panelX", x).putInt("panelY", y).apply();
    }
    public int bubbleX() { return safeInt("bubbleX", -1); }
    public int bubbleY() { return safeInt("bubbleY", -1); }
    public void setBubblePos(int x, int y) {
        prefs.edit().putInt("bubbleX", x).putInt("bubbleY", y).apply();
    }

    public int autoApproveCount() { return safeInt("autoApproveCount", 0); }
    public int bumpAutoApproveCount() { return bumpCounter("autoApproveCount"); }

    public int counter(String key) { return safeInt(key, 0); }
    public int bumpCounter(String key) {
        int n = Math.min(999_999, counter(key) + 1);
        prefs.edit().putInt(key, n).apply();
        return n;
    }
    public void resetCounters() {
        prefs.edit().putInt("autoApproveCount", 0)
                .putInt("autoChoiceCount", 0)
                .putInt("autoContinueCount", 0)
                .putInt("autoRetryCount", 0).apply();
    }

    // Defaults applied to newly added accounts (existing accounts keep theirs).
    public String defaultAutoChoiceMode() {
        return safeString("defaultAutoChoiceMode", "off");
    }
    public void setDefaultAutoChoiceMode(String v) {
        prefs.edit().putString("defaultAutoChoiceMode", v).apply();
    }
    public boolean defaultAutoContinue() { return safeBoolean("defaultAutoContinue", false); }
    public void setDefaultAutoContinue(boolean v) {
        prefs.edit().putBoolean("defaultAutoContinue", v).apply();
    }
    public boolean defaultAutoRetry() { return safeBoolean("defaultAutoRetry", false); }
    public void setDefaultAutoRetry(boolean v) {
        prefs.edit().putBoolean("defaultAutoRetry", v).apply();
    }

    /** Copy the current defaults onto every existing account. */
    public void applyDefaultsToAllAccounts() {
        for (Account a : accounts) {
            a.autoApprove = autoApprove();
            a.autoApproveMode = autoApproveMode();
            a.autoChoiceMode = defaultAutoChoiceMode();
            a.autoContinue = defaultAutoContinue();
            a.autoRetry = defaultAutoRetry();
            a.guardSensitive = guardSensitive();
        }
        saveAccounts();
    }

    /** External links: "browser" (default) or "inside" (overlay tab). */
    public String externalLinkMode() { return safeString("externalLinkMode", "browser"); }
    public void setExternalLinkMode(String v) { prefs.edit().putString("externalLinkMode", v).apply(); }

    /** Sesi WebView aktif maksimum (HUB v4.1.0): preset 2/3/5/8,
     *  nilai lama 1..5 dari stepper tetap valid (migrasi aman). */
    public int maxWarmTabs() {
        return SessionPoolPolicy.clamp(
                safeInt("maxWarmTabs", SessionPoolPolicy.DEFAULT));
    }
    public void setMaxWarmTabs(int v) {
        prefs.edit().putInt("maxWarmTabs", SessionPoolPolicy.clamp(v)).apply();
    }

    public boolean notifyDone() { return safeBoolean("notifyDone", true); }
    public void setNotifyDone(boolean v) { prefs.edit().putBoolean("notifyDone", v).apply(); }

    /** "system" | "dark" | "light" */
    public String themeMode() { return safeString("themeMode", "system"); }
    public void setThemeMode(String v) { prefs.edit().putString("themeMode", v).apply(); }

    public boolean secureScreen() { return safeBoolean("secureScreen", false); }
    public void setSecureScreen(boolean v) { prefs.edit().putBoolean("secureScreen", v).apply(); }

    public String lastAccountId() { return safeString("lastAccountId", null); }
    public void setLastAccountId(String id) {
        if (id == null) prefs.edit().remove("lastAccountId").apply();
        else prefs.edit().putString("lastAccountId", id).apply();
    }

    // ---- PIN unlock validity shared with the floating bubble (M2) ----
    // MainActivity refreshes this; the bubble panel honours the same
    // lock instead of bypassing the PIN.
    public void setPinUnlockValidUntil(long untilMs) {
        prefs.edit().putLong("pinUnlockValidUntil", untilMs).apply();
    }
    public boolean pinCurrentlyLocked() {
        if (!hasPin()) return false;
        return System.currentTimeMillis() > safeLong("pinUnlockValidUntil", 0);
    }

    // ---- Fallback-mode live cookie owner (H5) ----
    public String liveCookieOwnerId() {
        return safeString("liveCookieOwnerId", null);
    }
    public void setLiveCookieOwnerId(String id) {
        if (id == null) prefs.edit().remove("liveCookieOwnerId").apply();
        else prefs.edit().putString("liveCookieOwnerId", id).apply();
    }

    // ---- Theme & wallpaper ----
    public int themePreset() {
        if (prefs.contains("themePreset")) {
            return clamp(safeInt("themePreset", 0), 0, 6);
        }
        return "light".equals(themeMode()) ? 6 : 5; // Monitor Terang/Gelap ruang
    }
    public void setThemePreset(int v) {
        prefs.edit().putInt("themePreset", clamp(v, 0, 6)).apply();
    }

    /** UI opacity over the wallpaper, 40-100 (%). */
    public int wallpaperAlpha() {
        return clamp(safeInt("wallpaperAlpha", 92), 40, 100);
    }
    public void setWallpaperAlpha(int v) {
        prefs.edit().putInt("wallpaperAlpha", clamp(v, 40, 100)).apply();
    }

    public boolean wallpaperBlur() { return safeBoolean("wallpaperBlur", true); }
    public void setWallpaperBlur(boolean v) { prefs.edit().putBoolean("wallpaperBlur", v).apply(); }

    public boolean deckHaptics() { return safeBoolean("deckHaptics", true); }
    public void setDeckHaptics(boolean v) { prefs.edit().putBoolean("deckHaptics", v).apply(); }
    public boolean keepScreenOn() { return safeBoolean("keepScreenOn", false); }
    public void setKeepScreenOn(boolean v) { prefs.edit().putBoolean("keepScreenOn", v).apply(); }
    public boolean glassHemat() { return safeBoolean("glassHemat", true); }
    public void setGlassHemat(boolean v) { prefs.edit().putBoolean("glassHemat", v).apply(); }

    public boolean reduceAnimations() { return safeBoolean("reduceAnimations", false); }
    public void setReduceAnimations(boolean v) {
        prefs.edit().putBoolean("reduceAnimations", v).apply();
    }

    // ---- Global proxy (all accounts, unless an account overrides) ----
    public boolean globalProxyEnabled() { return safeBoolean("globalProxyEnabled", false); }
    public String globalProxyScheme() { return safeString("globalProxyScheme", "http"); }
    public String globalProxyHost() { return safeString("globalProxyHost", ""); }
    public int globalProxyPort() { return safeInt("globalProxyPort", 0); }
    public void setGlobalProxy(boolean enabled, String scheme, String host, int port) {
        prefs.edit().putBoolean("globalProxyEnabled",
                        enabled && isValidProxyHost(host) && port > 0)
                .putString("globalProxyScheme",
                        "socks5".equals(scheme) ? "socks5" : "http")
                .putString("globalProxyHost", cap(host == null ? "" : host.trim(), 253))
                .putInt("globalProxyPort", clamp(port, 0, 65535)).apply();
    }

    // ---- Runtime status shared with the floating bubble ----
    public void setRuntimeStatus(String accountId, String botState) {
        prefs.edit().putString("runtime_" + accountId, botState).apply();
    }
    public String runtimeStatus(String accountId) {
        return safeString("runtime_" + accountId, "idle");
    }

    /** Izin menunggu per akun (bridge state), dibaca panel
     *  melayang supaya ringkasannya data nyata, bukan tebakan. */
    public void setRuntimePendingApproval(String accountId, boolean v) {
        prefs.edit().putBoolean("pending_" + accountId, v).apply();
    }
    public boolean runtimePendingApproval(String accountId) {
        return safeBoolean("pending_" + accountId, false);
    }
    public int runtimePendingCount() {
        int n = 0;
        for (Account a : accounts) {
            if (runtimePendingApproval(a.id)) n++;
        }
        return n;
    }

    /** Sesi aktif terakhir yang diketahui MainActivity, untuk
     *  ringkasan panel melayang (n/maks). */
    public void setRuntimePoolSize(int n) {
        prefs.edit().putInt("runtime_pool_size", Math.max(0, n)).apply();
    }
    public int runtimePoolSize() {
        return Math.max(0, safeInt("runtime_pool_size", 0));
    }

    /** Cap sesi efektif runtime (v4.4.0, adaptif RAM) diterbitkan
     *  MainActivity untuk panel melayang. RUNTIME saja: tidak
     *  pernah menulis maxWarmTabs dan tidak ikut backup. */
    public void setRuntimeEffectiveCap(int n) {
        if (runtimeEffectiveCap(0) == n) return;
        prefs.edit().putInt("runtime_effective_cap",
                Math.max(0, n)).apply();
    }
    public int runtimeEffectiveCap(int fallback) {
        int v = safeInt("runtime_effective_cap", 0);
        return v > 0 ? v : fallback;
    }

    /** Pemeriksaan cache otomatis terakhir + hasil bersih
     *  terakhir (v4.4.0), ditampilkan apa adanya di Setelan. */
    public long lastAutoCacheCheckAt() {
        return safeLong("last_auto_cache_check_at", 0);
    }
    public void setLastAutoCacheCheckAt(long atMs) {
        prefs.edit().putLong("last_auto_cache_check_at", atMs).apply();
    }
    public String cacheCleanNote() {
        return safeString("cache_clean_note", "");
    }
    public void setCacheCleanNote(String note) {
        prefs.edit().putString("cache_clean_note",
                note == null ? "" : cap(note, 300)).apply();
    }

    /** Id akun yang sesinya benar-benar termuat (pool WebView),
     *  diterbitkan MainActivity supaya gelembung akun membaca
     *  status online yang sama persis dengan HUB (v4.3.0). */
    public void setRuntimeLoadedIds(java.util.Collection<String> ids) {
        StringBuilder sb = new StringBuilder();
        int n = 0;
        if (ids != null) {
            for (String id : ids) {
                if (id == null || id.isEmpty()) continue;
                if (sb.length() > 0) sb.append(',');
                sb.append(id);
                n++;
            }
        }
        prefs.edit().putString("runtime_loaded_ids", sb.toString())
                .putInt("runtime_pool_size", n)
                .apply();
    }
    public boolean runtimeLoaded(String accountId) {
        if (accountId == null) return false;
        String raw = safeString("runtime_loaded_ids", "");
        if (raw.isEmpty()) return false;
        for (String id : raw.split(",")) {
            if (accountId.equals(id)) return true;
        }
        return false;
    }

    /** Status sapuan "Setujui semua izin" (v4.2.0) dibaca panel
     *  melayang: teks progres + apakah sedang berjalan (tombol
     *  Stop hanya tampil saat benar-benar jalan). */
    public void setApproveAllStatus(String text, boolean running) {
        prefs.edit()
                .putString("approve_all_status",
                        text == null ? "" : cap(text, 300))
                .putBoolean("approve_all_running", running)
                .apply();
    }
    public String approveAllStatus() {
        return safeString("approve_all_status", "");
    }
    public boolean approveAllRunning() {
        return safeBoolean("approve_all_running", false);
    }

    /** Remove every per-account pref key (runtime status, open
     *  stats) when the account is deleted (M15). */
    public void clearAccountKeys(String accountId) {
        if (accountId == null) return;
        SharedPreferences.Editor ed = prefs.edit()
                .remove("runtime_" + accountId)
                .remove("pending_" + accountId)
                .remove("opens_total_" + accountId);
        for (String key : prefs.getAll().keySet()) {
            if (key.startsWith("opens_" + accountId + "_")) ed.remove(key);
        }
        if (accountId.equals(lastAccountId())) ed.remove("lastAccountId");
        if (accountId.equals(liveCookieOwnerId())) {
            ed.remove("liveCookieOwnerId");
        }
        ed.apply();
    }

    // ---- Open statistics (per account, per day) ----
    public void recordOpen(String accountId) {
        java.text.SimpleDateFormat fmt =
                new java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US);
        String day = fmt.format(new java.util.Date());
        String key = "opens_" + accountId + "_" + day;
        SharedPreferences.Editor ed = prefs.edit()
                .putInt(key, Math.min(999_999, safeInt(key, 0) + 1))
                .putInt("opens_total_" + accountId, Math.min(999_999,
                        safeInt("opens_total_" + accountId, 0) + 1));
        // Prune opens_* day keys older than 30 days (M18) so the
        // prefs file does not grow one key per account per day forever.
        java.util.Calendar cal = java.util.Calendar.getInstance();
        cal.add(java.util.Calendar.DAY_OF_YEAR, -30);
        String cutoff = fmt.format(cal.getTime());
        for (String k : prefs.getAll().keySet()) {
            if (!k.startsWith("opens_") || k.startsWith("opens_total_")) continue;
            String suffix = k.substring(k.lastIndexOf('_') + 1);
            if (suffix.length() == 8 && suffix.compareTo(cutoff) < 0) {
                ed.remove(k);
            }
        }
        ed.apply();
    }
    public int totalOpens(String accountId) {
        return safeInt("opens_total_" + accountId, 0);
    }
    public int opensLast7Days(String accountId) {
        int total = 0;
        java.util.Calendar cal = java.util.Calendar.getInstance();
        java.text.SimpleDateFormat fmt =
                new java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US);
        for (int i = 0; i < 7; i++) {
            total += safeInt("opens_" + accountId + "_" + fmt.format(cal.getTime()), 0);
            cal.add(java.util.Calendar.DAY_OF_YEAR, -1);
        }
        return total;
    }

    public boolean keepAlive() { return safeBoolean("keepAlive", false); }
    public void setKeepAlive(boolean v) { prefs.edit().putBoolean("keepAlive", v).apply(); }

    // ---- PIN lock (PBKDF2-HMAC-SHA256, persistent backoff; M7) ----
    private static final int PIN_KDF_ITERATIONS = 210_000;

    public boolean hasPin() {
        // contains() saja tidak cukup: pinHash bertipe salah dari data
        // lama akan membuat layar PIN tampil tapi checkPin selalu
        // gagal. Hash kosong/rusak = tidak ada PIN yang bisa dicek.
        return prefs.contains("pinHash")
                && !safeString("pinHash", "").isEmpty();
    }

    /** Returns false (and stores nothing) if hashing failed: an
     *  empty hash must never be persisted as a PIN. */
    public boolean setPin(String pin) {
        if (pin == null || pin.isEmpty()) {
            prefs.edit().remove("pinHash").remove("pinSalt")
                    .remove("pinKdf").remove("pinFailCount")
                    .remove("pinLockUntil").apply();
            return true;
        }
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        String hash = hashPinPbkdf2(pin, salt);
        if (hash == null || hash.isEmpty()) return false;
        prefs.edit()
                .putString("pinSalt", bytesToHex(salt))
                .putString("pinHash", hash)
                .putInt("pinKdf", 2)
                .remove("pinFailCount").remove("pinLockUntil")
                .apply();
        return true;
    }

    /** Milliseconds until PIN entry is allowed again (0 = allowed). */
    public long pinLockRemainingMs() {
        long until = safeLong("pinLockUntil", 0);
        return Math.max(0, until - System.currentTimeMillis());
    }

    public boolean checkPin(String pin) {
        if (pinLockRemainingMs() > 0) return false;
        String saltHex = safeString("pinSalt", "");
        String expected = safeString("pinHash", "");
        if (expected.isEmpty() || saltHex.isEmpty()) {
            return false; // fail closed (was fail-open)
        }
        byte[] salt;
        try {
            salt = hexToBytes(saltHex);
        } catch (Exception e) {
            return false;
        }
        boolean legacy = safeInt("pinKdf", 1) < 2;
        String actual = legacy ? hashPinLegacy(pin, salt)
                : hashPinPbkdf2(pin, salt);
        boolean ok = MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                actual.getBytes(StandardCharsets.UTF_8));
        if (ok) {
            prefs.edit().remove("pinFailCount").remove("pinLockUntil").apply();
            if (legacy) setPin(pin); // upgrade KDF transparently
            return true;
        }
        int fails = safeInt("pinFailCount", 0) + 1;
        SharedPreferences.Editor ed = prefs.edit().putInt("pinFailCount", fails);
        if (fails >= 5) {
            // 30s, 60s, 120s, ... capped at 15 minutes. Persisted, so
            // restarting the app does not reset the wait.
            long lockMs = Math.min(15L * 60_000,
                    30_000L << Math.min(5, fails - 5));
            ed.putLong("pinLockUntil", System.currentTimeMillis() + lockMs);
        }
        ed.apply();
        return false;
    }

    private static String hashPinPbkdf2(String pin, byte[] salt) {
        try {
            KeySpec spec = new PBEKeySpec(pin.toCharArray(), salt,
                    PIN_KDF_ITERATIONS, 256);
            SecretKeyFactory f =
                    SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
            return bytesToHex(f.generateSecret(spec).getEncoded());
        } catch (Exception e) {
            return "";
        }
    }

    private static String hashPinLegacy(String pin, byte[] salt) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            md.update(salt);
            byte[] digest = md.digest(pin.getBytes(StandardCharsets.UTF_8));
            for (int i = 0; i < 20000; i++) digest = md.digest(digest);
            return bytesToHex(digest);
        } catch (Exception e) {
            return "";
        }
    }

    private static String bytesToHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) sb.append(String.format("%02x", b));
        return sb.toString();
    }

    private static byte[] hexToBytes(String hex) {
        if (hex == null || hex.length() % 2 != 0) return new byte[0];
        byte[] out = new byte[hex.length() / 2];
        for (int i = 0; i < out.length; i++) {
            out[i] = (byte) Integer.parseInt(hex.substring(i * 2, i * 2 + 2), 16);
        }
        return out;
    }

    // ---- Backup (accounts, prompts, automation, proxy, theme, team;
    //      never cookies/sessions: per-profile WebView cookies cannot be
    //      read out, and a session file would be a master key) ----
    public String exportBackupJson() throws Exception {
        return exportBackupJson(null);
    }

    public String exportBackupJson(String teamJson) throws Exception {
        JSONObject root = new JSONObject();
        root.put("app", "my-muses");
        root.put("version", 3);
        root.put("exportedAt", System.currentTimeMillis());
        JSONArray acc = new JSONArray();
        for (Account a : accounts) {
            JSONObject o = new JSONObject();
            // id lets team memberIds/approval owners be remapped on
            // import (M7); it is not a credential.
            o.put("id", a.id);
            o.put("name", a.name);
            o.put("note", a.note);
            o.put("color", a.color);
            o.put("pinned", a.pinned);
            o.put("desktopUa", a.desktopUa);
            o.put("autoApprove", a.autoApprove);
            o.put("autoApproveMode", a.autoApproveMode);
            o.put("autoChoiceMode", a.autoChoiceMode);
            o.put("autoContinue", a.autoContinue);
            o.put("autoRetry", a.autoRetry);
            o.put("guardSensitive", a.guardSensitive);
            o.put("keepAwake", a.keepAwake);
            o.put("proxyEnabled", a.proxyEnabled);
            o.put("proxyScheme", a.proxyScheme);
            o.put("proxyHost", a.proxyHost);
            o.put("proxyPort", a.proxyPort);
            acc.put(o);
        }
        root.put("accounts", acc);
        JSONArray pr = new JSONArray();
        for (Prompt p : prompts) pr.put(p.toJson());
        root.put("prompts", pr);
        JSONObject settings = new JSONObject();
        settings.put("themePreset", themePreset());
        settings.put("wallpaperAlpha", wallpaperAlpha());
        settings.put("wallpaperBlur", wallpaperBlur());
        settings.put("deckHaptics", deckHaptics());
        settings.put("keepScreenOn", keepScreenOn());
        settings.put("glassHemat", glassHemat());
        settings.put("maxWarmTabs", maxWarmTabs());
        settings.put("externalLinkMode", externalLinkMode());
        settings.put("defaultAutoApprove", autoApprove());
        settings.put("defaultAutoApproveMode", autoApproveMode());
        settings.put("defaultGuardSensitive", guardSensitive());
        settings.put("defaultAutoChoiceMode", defaultAutoChoiceMode());
        settings.put("defaultAutoContinue", defaultAutoContinue());
        settings.put("defaultAutoRetry", defaultAutoRetry());
        settings.put("globalProxyEnabled", globalProxyEnabled());
        settings.put("globalProxyScheme", globalProxyScheme());
        settings.put("globalProxyHost", globalProxyHost());
        settings.put("globalProxyPort", globalProxyPort());
        root.put("settings", settings);
        if (teamJson != null) root.put("team", new JSONObject(teamJson));
        return root.toString(2);
    }

    public static final class ImportResult {
        public int accountsAdded;
        public int accountsSkipped;
        public int promptsAdded;
        public int promptsSkipped;
        /** Backup account id -> local account id, for team remap. */
        public final Map<String, String> idMap = new HashMap<>();
    }

    /** Imports a backup. Existing names are skipped (and counted, so
     *  partial imports are reported honestly). When
     *  includeSecuritySettings is false (the safe import), proxy /
     *  automation / external-link fields from the file are ignored:
     *  imported accounts start with automation off, guard on, no
     *  proxy, and global defaults/proxy/link mode are left untouched.
     *  All values are clamped/capped (S8): a hostile or corrupt file
     *  cannot create unbounded accounts/prompts or absurd settings. */
    public ImportResult importBackupJson(String json,
                                         boolean includeSecuritySettings)
            throws Exception {
        JSONObject root = new JSONObject(json);
        String app = root.optString("app", "");
        if (!app.equals("my-muses") && !app.equals("museng-switcher")
                && !app.equals("museng")) {
            throw new IllegalArgumentException("bukan backup My Muses");
        }
        if (root.optInt("version", 0) > 3) {
            throw new IllegalArgumentException("versi backup terlalu baru");
        }
        ImportResult result = new ImportResult();
        JSONArray acc = root.optJSONArray("accounts");
        if (acc != null) {
            for (int i = 0; i < acc.length(); i++) {
                JSONObject o = acc.optJSONObject(i);
                if (o == null) { result.accountsSkipped++; continue; }
                String name = cap(o.optString("name", "").trim(), 80);
                if (name.isEmpty()) { result.accountsSkipped++; continue; }
                String oldId = cap(o.optString("id", ""), 80);
                Account existing = null;
                for (Account a : accounts) {
                    if (a.name.equalsIgnoreCase(name)) { existing = a; break; }
                }
                if (existing != null) {
                    if (!oldId.isEmpty()) result.idMap.put(oldId, existing.id);
                    result.accountsSkipped++;
                    continue;
                }
                if (accounts.size() >= 50) {
                    result.accountsSkipped++;
                    continue;
                }
                Account a = addAccount(name,
                        cap(o.optString("note", ""), 200),
                        o.optInt("color", 0xFF0F766E));
                if (!oldId.isEmpty()) result.idMap.put(oldId, a.id);
                a.pinned = o.optBoolean("pinned", false);
                a.desktopUa = o.optBoolean("desktopUa", false);
                if (includeSecuritySettings && o.has("autoApprove")) {
                    a.autoApprove = o.optBoolean("autoApprove", false);
                    a.autoApproveMode = "always".equals(
                            o.optString("autoApproveMode", "once"))
                            ? "always" : "once";
                    String choice = o.optString("autoChoiceMode", "off");
                    a.autoChoiceMode = ("safe".equals(choice)
                            || "aggressive".equals(choice)) ? choice : "off";
                    a.autoContinue = o.optBoolean("autoContinue", false);
                    a.autoRetry = o.optBoolean("autoRetry", false);
                    a.guardSensitive = o.optBoolean("guardSensitive", true);
                    a.keepAwake = o.optBoolean("keepAwake", false);
                    String host = cap(o.optString("proxyHost", "").trim(), 253);
                    int port = clamp(o.optInt("proxyPort", 0), 0, 65535);
                    a.proxyEnabled = o.optBoolean("proxyEnabled", false)
                            && isValidProxyHost(host) && port > 0;
                    a.proxyScheme = "socks5".equals(
                            o.optString("proxyScheme", "http"))
                            ? "socks5" : "http";
                    a.proxyHost = host;
                    a.proxyPort = port;
                } else {
                    // Safe import: never inherit automation/proxy.
                    a.autoApprove = false;
                    a.autoChoiceMode = "off";
                    a.autoContinue = false;
                    a.autoRetry = false;
                    a.guardSensitive = true;
                    a.proxyEnabled = false;
                    a.proxyHost = "";
                    a.proxyPort = 0;
                }
                result.accountsAdded++;
            }
        }
        JSONArray pr = root.optJSONArray("prompts");
        if (pr != null) {
            for (int i = 0; i < pr.length(); i++) {
                JSONObject o = pr.optJSONObject(i);
                if (o == null) { result.promptsSkipped++; continue; }
                Prompt prompt = Prompt.fromJson(o);
                boolean exists = false;
                for (Prompt q : prompts) {
                    if (q.title.equalsIgnoreCase(prompt.title)) {
                        exists = true;
                        break;
                    }
                }
                if (exists || prompt.body.isEmpty() || prompts.size() >= 200) {
                    result.promptsSkipped++;
                    continue;
                }
                prompt.id = UUID.randomUUID().toString();
                prompts.add(prompt);
                result.promptsAdded++;
            }
        }
        JSONObject settings = root.optJSONObject("settings");
        if (settings != null) {
            setThemePreset(settings.optInt("themePreset", themePreset()));
            setWallpaperAlpha(settings.optInt("wallpaperAlpha",
                    wallpaperAlpha()));
            setWallpaperBlur(settings.optBoolean("wallpaperBlur",
                    wallpaperBlur()));
            setDeckHaptics(settings.optBoolean("deckHaptics", deckHaptics()));
            setKeepScreenOn(settings.optBoolean("keepScreenOn", keepScreenOn()));
            setGlassHemat(settings.optBoolean("glassHemat", glassHemat()));
            setMaxWarmTabs(settings.optInt("maxWarmTabs", maxWarmTabs()));
            if (includeSecuritySettings) {
                String linkMode = settings.optString("externalLinkMode",
                        externalLinkMode());
                setExternalLinkMode("inside".equals(linkMode)
                        ? "inside" : "browser");
                setAutoApprove(settings.optBoolean("defaultAutoApprove",
                        autoApprove()));
                setAutoApproveMode("always".equals(settings.optString(
                        "defaultAutoApproveMode", autoApproveMode()))
                        ? "always" : "once");
                setGuardSensitive(settings.optBoolean(
                        "defaultGuardSensitive", guardSensitive()));
                String choice = settings.optString("defaultAutoChoiceMode",
                        defaultAutoChoiceMode());
                setDefaultAutoChoiceMode(("safe".equals(choice)
                        || "aggressive".equals(choice)) ? choice : "off");
                setDefaultAutoContinue(settings.optBoolean(
                        "defaultAutoContinue", defaultAutoContinue()));
                setDefaultAutoRetry(settings.optBoolean("defaultAutoRetry",
                        defaultAutoRetry()));
                setGlobalProxy(settings.optBoolean("globalProxyEnabled",
                                false),
                        settings.optString("globalProxyScheme", "http"),
                        settings.optString("globalProxyHost", ""),
                        settings.optInt("globalProxyPort", 0));
            }
            // Safe import deliberately ignores externalLinkMode (S8):
            // a backup must not silently switch external links into
            // the in-app overlay.
        }
        saveAccounts();
        savePrompts();
        return result;
    }
}

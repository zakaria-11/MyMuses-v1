package id.jek.museng;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import android.webkit.CookieManager;
import android.webkit.WebStorage;

import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.Iterator;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Fallback session storage for devices whose WebView provider does not
 * support MULTI_PROFILE isolation. Cookies for the session hosts are
 * snapshotted per account, encrypted with an AndroidKeyStore key, and
 * swapped when switching accounts (only one live tab in this mode).
 */
public final class CookieSnapshots {

    // Narrow scope (M3): only the Muse session and its auth endpoints.
    // Broad IdP site cookies (facebook.com, instagram.com, meta.com) are
    // deliberately not snapshotted.
    private static final String[] SESSION_URLS = {
            "https://muse.ai/",
            "https://www.muse.ai/",
            "https://auth.meta.com/",
            "https://accounts.google.com/"
    };
    private static final String KEY_ALIAS = "museng_cookie_snapshot_key";

    private CookieSnapshots() { }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences("museng_cookies", Context.MODE_PRIVATE);
    }

    public static void save(Context ctx, String accountId) {
        if (accountId == null) return;
        try {
            JSONObject map = new JSONObject();
            CookieManager cm = CookieManager.getInstance();
            for (String url : SESSION_URLS) {
                String cookies = cm.getCookie(url);
                if (cookies != null && !cookies.isEmpty()) map.put(url, cookies);
            }
            if (map.length() == 0) {
                // Logged out / no cookies: an old snapshot must not
                // resurrect the session on the next switch.
                prefs(ctx).edit().remove(accountId).apply();
                return;
            }
            prefs(ctx).edit().putString(accountId, encrypt(map.toString())).apply();
        } catch (Exception ignored) { }
    }

    public static void restore(Context ctx, String accountId) {
        restore(ctx, accountId, null);
    }

    /** Restore is asynchronous: setCookie must wait for the
     *  removeAllCookies callback, otherwise the removal can land
     *  after the restore and wipe the session just restored.
     *  onDone runs on the main thread when cookies are in place. */
    public static void restore(Context ctx, String accountId,
                               Runnable onDone) {
        try {
            CookieManager cm = CookieManager.getInstance();
            cm.removeAllCookies(value -> {
                try {
                    try {
                        WebStorage.getInstance().deleteAllData();
                    } catch (Throwable ignored) { }
                    String stored = prefs(ctx).getString(accountId, null);
                    if (stored != null) {
                        JSONObject map = new JSONObject(decrypt(stored));
                        Iterator<String> keys = map.keys();
                        while (keys.hasNext()) {
                            String url = keys.next();
                            // Only restore URLs in the current narrow
                            // allowlist; older snapshots may contain
                            // broader IdP hosts.
                            boolean allowed = false;
                            for (String u : SESSION_URLS) {
                                if (u.equals(url)) { allowed = true; break; }
                            }
                            if (!allowed) continue;
                            String host = android.net.Uri.parse(url).getHost();
                            for (String pair : map.getString(url).split(";")) {
                                String cookie = pair.trim();
                                if (cookie.isEmpty()
                                        || !cookie.contains("=")) continue;
                                // HttpOnly restored: session cookies
                                // must not become readable from
                                // document.cookie. No Expires: we
                                // never extend a cookie's lifetime
                                // beyond what the server set.
                                String cookieValue = cookie
                                        + "; Domain=" + host
                                        + "; Path=/; Secure; HttpOnly";
                                cm.setCookie(url, cookieValue);
                            }
                        }
                    }
                    cm.flush();
                } catch (Exception ignored) { }
                if (onDone != null) {
                    new android.os.Handler(android.os.Looper.getMainLooper())
                            .post(onDone);
                }
            });
        } catch (Exception ignored) {
            if (onDone != null) onDone.run();
        }
    }

    public static void delete(Context ctx, String accountId) {
        prefs(ctx).edit().remove(accountId).apply();
    }

    private static SecretKey key() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (ks.containsAlias(KEY_ALIAS)) {
            return ((KeyStore.SecretKeyEntry) ks.getEntry(KEY_ALIAS, null)).getSecretKey();
        }
        KeyGenerator gen = KeyGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        gen.init(new KeyGenParameterSpec.Builder(KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build());
        return gen.generateKey();
    }

    private static String encrypt(String plain) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key());
        byte[] iv = cipher.getIV();
        byte[] data = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
        byte[] joined = new byte[iv.length + data.length];
        System.arraycopy(iv, 0, joined, 0, iv.length);
        System.arraycopy(data, 0, joined, iv.length, data.length);
        return Base64.encodeToString(joined, Base64.NO_WRAP);
    }

    private static String decrypt(String stored) throws Exception {
        byte[] joined = Base64.decode(stored, Base64.NO_WRAP);
        byte[] iv = new byte[12];
        System.arraycopy(joined, 0, iv, 0, 12);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, iv));
        byte[] data = cipher.doFinal(joined, 12, joined.length - 12);
        return new String(data, StandardCharsets.UTF_8);
    }
}

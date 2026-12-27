package id.jek.museng;

import android.content.Context;
import android.content.Intent;

import java.security.MessageDigest;
import java.security.SecureRandom;

/**
 * Token rahasia intent internal (audit keamanan v4.3.0 HIGH:
 * intent injection; rotasi per proses v4.3.1).
 * MainActivity exported untuk launcher, jadi extra
 * panelAction/openAccountId/fillText dari app lain harus
 * diabaikan total. Hanya intent yang distempel token rahasia
 * ini (panel melayang, notifikasi kita sendiri) yang
 * dipercaya.
 *
 * Token HANYA hidup di memori proses ini: dibuat acak saat
 * pertama dipakai dan tidak pernah disimpan ke disk/backup/
 * log. Proses mati = token berganti; intent lama (mis. tap
 * notifikasi dari proses sebelumnya) tidak lagi membawa
 * token valid, jadi extra internalnya diabaikan dan app
 * terbuka normal tanpa aksi — degradasi jujur, bukan celah.
 * Semua komponen app berjalan di satu proses yang sama.
 */
final class InternalIntentAuth {

    static final String EXTRA = "id.jek.museng.extra.INTERNAL_TOKEN";
    private static final String LEGACY_PREF = "internal_intent_token";
    private static volatile String processToken;
    private static volatile boolean legacyPurged;

    private InternalIntentAuth() { }

    static String token(Context ctx) {
        purgeLegacyToken(ctx);
        return processToken();
    }

    /** Token proses ini; dibuat sekali per proses. */
    static String processToken() {
        String t = processToken;
        if (t != null) return t;
        synchronized (InternalIntentAuth.class) {
            if (processToken == null) {
                processToken = generateToken(new SecureRandom());
            }
            return processToken;
        }
    }

    /**
     * Simulasi proses baru untuk tes: token diganti total,
     * token lama tidak berlaku lagi. Produksi tidak memanggil
     * ini — proses baru mengganti static field dengan sendirinya.
     */
    static synchronized String rotateForNewProcess() {
        processToken = generateToken(new SecureRandom());
        return processToken;
    }

    static String generateToken(SecureRandom random) {
        byte[] raw = new byte[32];
        random.nextBytes(raw);
        StringBuilder sb = new StringBuilder();
        for (byte b : raw) sb.append(String.format("%02x", b));
        return sb.toString();
    }

    /** Token persisten versi lama dihapus dari disk sekali. */
    private static void purgeLegacyToken(Context ctx) {
        if (legacyPurged || ctx == null) return;
        legacyPurged = true;
        try {
            ctx.getSharedPreferences("museng", Context.MODE_PRIVATE)
                    .edit().remove(LEGACY_PREF).apply();
        } catch (Throwable ignored) { }
    }

    static Intent stamp(Context ctx, Intent intent) {
        intent.putExtra(EXTRA, token(ctx));
        return intent;
    }

    static boolean isValid(Context ctx, Intent intent) {
        if (intent == null) return false;
        String provided = null;
        try {
            provided = intent.getStringExtra(EXTRA);
        } catch (Throwable ignored) { }
        return isValidToken(provided, token(ctx));
    }

    /** Perbandingan konstan-waktu; kosong/null selalu gagal. */
    static boolean isValidToken(String provided, String expected) {
        if (provided == null || expected == null
                || provided.isEmpty() || expected.isEmpty()) {
            return false;
        }
        return MessageDigest.isEqual(
                provided.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                expected.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    /**
     * Keputusan gerbang intent: extra internal apa pun tanpa
     * token valid diabaikan total, termasuk approve_all.
     */
    static boolean shouldHandle(boolean hasInternalExtras,
                                boolean tokenValid) {
        return !hasInternalExtras || tokenValid;
    }
}

package id.jek.museng;

/**
 * Batas cache otomatis aman (v4.4.0), logika murni.
 *
 * Pembersihan otomatis HANYA menyentuh cache: clearCache(true)
 * tab pool + isi cacheDir/externalCacheDir. Cookie, sesi login,
 * profil WebView, dan app_webview tidak pernah disentuh jalur
 * ini (dikunci statis di tests/check-regressions.py).
 */
final class CachePolicy {

    static final long MIN_LIMIT_BYTES = 50L * 1024L * 1024L;
    static final long MAX_LIMIT_BYTES = 300L * 1024L * 1024L;
    static final long DEFAULT_LIMIT_BYTES = 150L * 1024L * 1024L;
    /** Jeda minimum antar pemeriksaan otomatis. */
    static final long AUTO_CHECK_INTERVAL_MS = 6L * 60L * 60L * 1000L;

    private CachePolicy() { }

    /** Batas otomatis: ~2% ruang total, dijepit 50-300 MB.
     *  Ruang tak dikenal memakai default 150 MB. */
    static long limitBytes(long totalStorageBytes) {
        if (totalStorageBytes <= 0) return DEFAULT_LIMIT_BYTES;
        long twoPercent = totalStorageBytes / 50L;
        return Math.max(MIN_LIMIT_BYTES,
                Math.min(MAX_LIMIT_BYTES, twoPercent));
    }

    static boolean shouldClean(long cacheBytes, long limitBytes) {
        return limitBytes > 0 && cacheBytes > limitBytes;
    }

    /** Pemeriksaan otomatis boleh jalan lagi? */
    static boolean autoCheckDue(long lastCheckAtMs, long nowMs) {
        if (lastCheckAtMs <= 0) return true;
        return nowMs - lastCheckAtMs >= AUTO_CHECK_INTERVAL_MS;
    }

    /** Byte yang benar-benar terbebas, tidak pernah negatif. */
    static long freedBytes(long beforeBytes, long afterBytes) {
        return Math.max(0L, beforeBytes - afterBytes);
    }
}

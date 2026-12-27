package id.jek.museng;

/**
 * Logika murni target tinggi keyboard (v4.3.4, diperketat
 * v4.4.0). API query insets maksimum IME dibuang total karena
 * crash di OEM (IllegalArgumentException "Unable to query
 * maximum insets for IME", HP v4.3.3). Target diambil dari
 * upperBound animasi insets + cache per ukuran window +
 * koreksi settle.
 *
 * Perbaikan verifikasi Aras v4.4.0:
 * - Threshold settle kecil (2dp): selisih kecil tetap
 *   terkoreksi, tidak menyisakan celah permanen 24dp.
 * - Kunci cache mencakup ukuran window (lebar x tinggi bucket),
 *   bukan orientasi saja, agar split-screen/floating window
 *   tidak meracuni cache layar penuh.
 * - Generation counter animasi: callback animasi lama yang
 *   tumpang tindih tidak menimpa yang baru.
 * - Emit hanya bila nilai (bars/target) benar berubah.
 */
public final class ImePolicy {

    /** Jeda settle setelah animasi/apply terakhir (ms). */
    public static final long SETTLE_MS = 160L;

    /** Ambang koreksi settle dalam dp (kecil, anti celah). */
    public static final float SETTLE_THRESHOLD_DP = 2f;

    private ImePolicy() { }

    public static int settleThresholdPx(float density) {
        return Math.max(1, Math.round(SETTLE_THRESHOLD_DP
                * Math.max(0.1f, density)));
    }

    /** Target dari upperBound animasi; upperBound kosong
     *  (OEM tanpa animasi) memakai cache ukuran window ini. */
    public static int animationTarget(int upperBoundPx,
                                      int cachedPx) {
        if (upperBoundPx > 0) return upperBoundPx;
        return Math.max(0, cachedPx);
    }

    /** Target saat insets biasa tiba tanpa animasi berjalan:
     *  cache didahulukan (anti-flicker, satu layout), belum ada
     *  cache memakai nilai terlihat saat ini. */
    public static int applyTarget(boolean imeVisible,
                                  int visiblePx, int cachedPx,
                                  int currentTargetPx) {
        if (!imeVisible) return 0;
        if (currentTargetPx > 0) return currentTargetPx;
        if (cachedPx > 0) return cachedPx;
        return Math.max(0, visiblePx);
    }

    /** Koreksi settle 160ms: nilai terlihat akhir yang beda
     *  dari target melebihi ambang kecil menggantikan target.
     *  Keyboard tertutup (0) selalu menang. */
    public static int settleCorrection(int currentTargetPx,
                                       int settledVisiblePx,
                                       int thresholdPx) {
        if (settledVisiblePx <= 0) return 0;
        if (currentTargetPx <= 0) return settledVisiblePx;
        int diff = Math.abs(settledVisiblePx - currentTargetPx);
        return diff > Math.max(0, thresholdPx)
                ? settledVisiblePx : currentTargetPx;
    }

    /** Cache tinggi keyboard hanya diperbarui nilai positif
     *  yang terbukti terlihat. */
    public static int cacheUpdate(int cachedPx, int observedPx) {
        return observedPx > 0 ? observedPx : Math.max(0, cachedPx);
    }

    /** Indeks cache lama: 0 portrait, 1 landscape. */
    public static int orientationIndex(boolean landscape) {
        return landscape ? 1 : 0;
    }

    /**
     * Kunci cache: orientasi + bucket ukuran window 160dp.
     * Split-screen setengah layar dan floating window mendapat
     * kunci berbeda dari layar penuh walau orientasi sama.
     * Ukuran tak dikenal (0) memakai bucket 0 tersendiri.
     */
    public static String cacheKey(boolean landscape, int widthPx,
                                  int heightPx, float density) {
        float d = Math.max(0.1f, density);
        int wBucket = Math.max(0, Math.round(widthPx / d / 160f));
        int hBucket = Math.max(0, Math.round(heightPx / d / 160f));
        return (landscape ? "L" : "P") + wBucket + "x" + hBucket;
    }

    /** Animasi baru menaikkan generasi; callback dengan
     *  generasi lama tidak boleh menerapkan apa pun. */
    public static boolean isCurrentGeneration(int callbackGen,
                                              int currentGen) {
        return callbackGen == currentGen && currentGen > 0;
    }

    /** Emit hanya bila target atau bars benar berubah. */
    public static boolean shouldEmit(int prevTargetPx,
                                     int nextTargetPx,
                                     boolean barsChanged,
                                     boolean firstEmit) {
        return firstEmit || barsChanged
                || prevTargetPx != nextTargetPx;
    }
}

package id.jek.museng;

/** Keputusan murni tampilan muat Web (v1.1.2): skeleton penuh
 *  hanya muat pertama; reload halaman yang sudah ada cukup
 *  progress 3dp; retry hanya error/timeout, lebar wrap terbatas. */
final class WebLoadPolicy {
    enum Mode { FIRST_LOAD, RELOADING, ERROR, READY }

    static final long TIMEOUT_MS = 12_000L;
    static final int RETRY_MIN_DP = 160;
    static final int RETRY_MAX_DP = 240;

    // Z-order Web (Aras): satu modal pada satu waktu.
    static final int Z_WEB = 0;
    static final int Z_SKELETON = 10;
    static final int Z_BUBBLE = 20;
    static final int Z_PROGRESS = 30;
    static final int Z_SCRIM = 40;
    static final int Z_DOCK = 50;
    static final int Z_SHEET = 60;
    static final int Z_DIALOG = 70;

    private WebLoadPolicy() { }

    static Mode decide(boolean hasCommittedUrl, int progress,
                       boolean error, long loadingForMs) {
        if (error || (progress < 100 && loadingForMs >= TIMEOUT_MS
                && loadingForMs > 0)) {
            return Mode.ERROR;
        }
        if (progress >= 100) return Mode.READY;
        return hasCommittedUrl ? Mode.RELOADING : Mode.FIRST_LOAD;
    }

    static boolean skeletonVisible(Mode mode) {
        return mode == Mode.FIRST_LOAD || mode == Mode.ERROR;
    }

    static boolean retryVisible(Mode mode) {
        return mode == Mode.ERROR;
    }

    static boolean progressVisible(Mode mode, int progress) {
        return progress < 100 && mode != Mode.READY;
    }

    static int retryWidthDp(int availableDp) {
        if (availableDp <= 0) return RETRY_MIN_DP;
        return Math.max(RETRY_MIN_DP,
                Math.min(RETRY_MAX_DP, availableDp));
    }
}

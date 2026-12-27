package id.jek.museng;

/**
 * Logika murni scroll Web (v1.1.1): batas WebView di atas
 * bottom nav, overlay hanya mengonsumsi sentuhan di kontrolnya,
 * swipe menaikkan scrollY, dan sheet web maks 85dvh. Tanpa
 * Android supaya bisa diuji JVM di gate.
 */
public final class WebScrollPolicy {

    public static final int SHEET_MAX_DVH_PERCENT = 85;

    private WebScrollPolicy() { }

    /** Dasar area konten/WebView: tinggi root dikurangi padding
     *  bawah root (system nav atau IME, tidak dijumlahkan) dan
     *  tinggi bottom nav bila tampil. Hasilnya tepat di atas nav. */
    public static int webBottomBound(int rootHeightPx,
                                     int rootBottomPaddingPx,
                                     int bottomNavHeightPx,
                                     boolean bottomNavVisible) {
        int bound = Math.max(0, rootHeightPx)
                - Math.max(0, rootBottomPaddingPx)
                - (bottomNavVisible
                        ? Math.max(0, bottomNavHeightPx) : 0);
        return Math.max(0, bound);
    }

    public static boolean webAboveNav(int webBottomPx, int navTopPx) {
        return webBottomPx <= navTopPx;
    }

    /** Overlay MATCH_PARENT (skeleton) tidak boleh menelan swipe
     *  atau long-press di luar kontrol nyatanya (tombol Coba lagi):
     *  sentuhan di luar kontrol diteruskan ke WebView di bawahnya. */
    public static boolean overlayConsumesTouch(boolean insideControl) {
        return insideControl;
    }

    /** Swipe jari ke atas (dy negatif) menaikkan scrollY halaman,
     *  dijepit 0..max. */
    public static int scrollYAfterSwipe(int startScrollY,
                                        int fingerDyPx,
                                        int maxScrollY) {
        int next = Math.max(0, startScrollY) - fingerDyPx;
        return Math.max(0, Math.min(next, Math.max(0, maxScrollY)));
    }

    /** Selama DOWN/MOVE di WebView, parent tidak boleh intercept
     *  (nested/pull-refresh): gestur milik halaman. */
    public static boolean disallowParentIntercept(boolean downOrMove) {
        return downOrMove;
    }

    /** Long-press seleksi teks tidak terhalang overlay yang hanya
     *  visual; hanya kontrol nyata di atasnya yang mengonsumsi. */
    public static boolean longPressSelectionAllowed(
            boolean overlayVisible, boolean insideControl) {
        return !overlayVisible || !overlayConsumesTouch(insideControl);
    }

    public static int sheetMaxHeightPx(int viewportHeightPx) {
        return Math.max(0, viewportHeightPx)
                * SHEET_MAX_DVH_PERCENT / 100;
    }
}

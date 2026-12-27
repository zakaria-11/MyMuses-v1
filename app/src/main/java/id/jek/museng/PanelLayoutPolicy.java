package id.jek.museng;

/**
 * Logika murni tata letak panel melayang + insets keyboard +
 * konfirmasi guard (bug HP v4.3.1). Tanpa Android supaya bisa
 * diuji JVM di gate.
 *
 * Panel overlay tidak boleh menutupi bottom nav aplikasi maupun
 * keyboard: dasar panel selalu di atas cadangan bawah terbesar
 * antara tinggi nav dan tinggi IME. Composer layar Tim menempel
 * di atas keyboard karena padding bawah root = IME saat keyboard
 * terbuka dan bottom nav disembunyikan selama itu.
 */
public final class PanelLayoutPolicy {

    /** Panel ringkas maks 55% tinggi layar. */
    public static final int PANEL_MAX_HEIGHT_PERCENT = 55;
    /** Bubble kecil maks 52dp. */
    public static final int BUBBLE_SIZE_DP = 52;

    public static int panelCapPx(int screenH) {
        return Math.max(0, screenH) * PANEL_MAX_HEIGHT_PERCENT / 100;
    }

    /** Snap tepi separuh sembunyi: x boleh -setengah bubble
     *  di kiri atau screen-setengah di kanan. */
    public static int clampBubbleX(int x, int bubbleW, int screenW) {
        int half = Math.max(0, bubbleW) / 2;
        return Math.max(-half,
                Math.min(x, Math.max(-half, screenW - half)));
    }

    public static int snapBubbleX(int x, int bubbleW, int screenW) {
        int half = Math.max(0, bubbleW) / 2;
        return x + bubbleW / 2 < screenW / 2
                ? -half : Math.max(-half, screenW - half);
    }

    private PanelLayoutPolicy() { }

    /** Cadangan bawah panel: nav atau keyboard, yang lebih besar. */
    public static int bottomReserve(int navReservePx, int imePx) {
        return Math.max(Math.max(0, navReservePx), Math.max(0, imePx));
    }

    public static int clampX(int x, int panelW, int screenW) {
        int max = Math.max(0, screenW - Math.max(0, panelW));
        return Math.max(0, Math.min(x, max));
    }

    /** y terbesar yang masih menaruh dasar panel di atas cadangan
     *  bawah (bottom nav / keyboard); panel lebih tinggi dari ruang
     *  yang tersedia menempel di atas (y=0) dan menyusut lewat
     *  maxPanelHeight, tidak pernah keluar layar ke bawah. */
    public static int clampY(int y, int panelH, int screenH,
                             int navReservePx, int imePx) {
        int reserve = bottomReserve(navReservePx, imePx);
        int max = Math.max(0, screenH - reserve - Math.max(0, panelH));
        return Math.max(0, Math.min(y, max));
    }

    /** Tinggi maksimum panel agar muat di antara cadangan atas
     *  (status bar) dan cadangan bawah (nav/keyboard). */
    public static int maxPanelHeight(int screenH, int topReservePx,
                                     int navReservePx, int imePx,
                                     int capPx, int minPx) {
        int available = screenH - Math.max(0, topReservePx)
                - bottomReserve(navReservePx, imePx);
        int capped = Math.min(Math.max(0, capPx), available);
        return Math.max(Math.min(Math.max(0, minPx), available), capped);
    }

    /** Padding bawah root aplikasi: keyboard terbuka -> setinggi
     *  IME (composer menempel tepat di atasnya); tertutup ->
     *  navigation bar sistem. Tidak dijumlahkan, tidak ada area
     *  kosong besar di bawah composer. */
    public static int rootBottomPadding(int barsBottomPx, int imePx) {
        return imePx > 0 ? imePx : Math.max(0, barsBottomPx);
    }

    /** Bottom nav disembunyikan selama keyboard terbuka supaya
     *  tidak melayang di atas keyboard memakan ruang composer. */
    public static boolean bottomNavVisible(int imePx) {
        return imePx <= 0;
    }

    /** Tinggi IME target akhir: selama animasi buka/tutup keyboard
     *  insets berjalan per frame; menerapkan tiap nilai membuat
     *  WebView ter-resize beruntun, blank, dan berkedip (video HP
     *  v4.3.1). Pakai tinggi akhir (ignoringVisibility) begitu IME
     *  terlihat, 0 begitu tidak terlihat: satu perubahan layout. */
    public static int effectiveIme(boolean imeVisible,
                                   int imeIgnoringVisibilityPx) {
        return imeVisible ? Math.max(0, imeIgnoringVisibilityPx) : 0;
    }

    /** Tinggi konten tidak pernah nol/negatif walau IME+nav+atas
     *  melebihi layar: lantai minimum menjaga WebView tetap
     *  terlihat menyusut di atas keyboard. */
    public static int contentHeight(int screenH, int topPx,
                                    int bottomPaddingPx, int navHeightPx,
                                    boolean navVisible, int minPx) {
        int h = screenH - Math.max(0, topPx)
                - Math.max(0, bottomPaddingPx)
                - (navVisible ? Math.max(0, navHeightPx) : 0);
        return Math.max(Math.max(0, minPx), h);
    }

    /** Layout hanya diterapkan bila target IME berubah; nilai
     *  animasi di tengah transisi tidak mengosongkan WebView. */
    public static boolean imeTargetChanged(int prevEffectiveIme,
                                           int nextEffectiveIme) {
        return prevEffectiveIme != nextEffectiveIme;
    }

    /** Tanda tangan dedupe insets: SEMUA sisi bars (top/left/
     *  right/bottom) + IME target. Dedupe lama hanya membandingkan
     *  IME + bars.bottom sehingga perubahan cutout/rotasi yang
     *  mengubah sisi lain tertelan dan padding basi (v4.3.3). */
    public static long insetsSignature(int top, int left, int right,
                                       int bottom, int ime) {
        long sig = 1469598103934665603L;
        int[] vals = {top, left, right, bottom, ime};
        for (int v : vals) {
            sig ^= (v & 0xffffffffL);
            sig *= 1099511628211L;
        }
        return sig;
    }

    public static boolean insetsChanged(long prevSignature,
                                        int top, int left, int right,
                                        int bottom, int ime) {
        return prevSignature != insetsSignature(
                top, left, right, bottom, ime);
    }

    /** Lebar panel px -> dp dengan density float + round. Cara
     *  lama densityDpi/160 (pembagian integer) salah di density
     *  non-kelipatan 160, mis. 420dpi -> 2 bukan 2,625 (v4.3.3). */
    public static int panelWidthDp(int widthPx, float density) {
        if (density <= 0f) return Math.max(0, widthPx);
        return Math.max(0, Math.round(widthPx / density));
    }

    /** Chrome Web (rel panel + pill URL) disembunyikan saat
     *  keyboard terbuka agar ruang chat cukup di layar kecil;
     *  bilah identitas tetap terlihat. */
    public static boolean webChromeVisible(int imePx) {
        return imePx <= 0;
    }

    /** Lantai tinggi WebView (dp): tidak pernah nol/negatif. */
    public static final int MIN_WEB_HEIGHT_DP = 160;

    /** Mematikan guard sensitif wajib konfirmasi; menyalakan
     *  kembali tidak. Kunci otomasi lain tidak dikonfirmasi. */
    public static boolean guardNeedsConfirm(String key, boolean turnOn) {
        return "guard".equals(key) && !turnOn;
    }

    /** State guard selain ON penuh (OFF/sebagian) tampil warna
     *  peringatan di panel/HUB/dialog. */
    public static boolean guardWarning(String state) {
        return !"ON".equals(state);
    }

    /** Konfirmasi dua ketuk panel overlay masih berlaku. */
    public static boolean twoTapValid(long armedAtMs, long nowMs,
                                      long windowMs) {
        return armedAtMs > 0 && nowMs >= armedAtMs
                && nowMs - armedAtMs <= windowMs;
    }
}

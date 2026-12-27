package id.jek.museng;

/** JVM harness WebScrollPolicy (v1.1.1 scroll Web nyangkut). */
public class WebScrollPolicyTest {
    static int passed = 0;

    static void check(String name, boolean cond) {
        if (!cond) throw new AssertionError("FAIL: " + name);
        passed++;
        System.out.println("ok - " + name);
    }

    public static void main(String[] args) {
        // Root 2400, padding system nav 120, bottom nav 180:
        // dasar WebView 2100 = tepat tepi atas bottom nav.
        int bound = WebScrollPolicy.webBottomBound(2400, 120, 180, true);
        check("bounds WebView di atas bottom nav",
                bound == 2100
                        && WebScrollPolicy.webAboveNav(bound, 2100));
        check("WebView menembus nav terdeteksi",
                !WebScrollPolicy.webAboveNav(2200, 2100));
        // IME terbuka: nav sembunyi, padding = IME saja (tidak
        // dijumlah nav+IME), dasar WebView di atas keyboard.
        check("IME: nav sembunyi tanpa padding dobel",
                WebScrollPolicy.webBottomBound(2400, 900, 180, false)
                        == 1500);
        check("overlay di luar kontrol tidak mengonsumsi sentuhan",
                !WebScrollPolicy.overlayConsumesTouch(false)
                        && WebScrollPolicy.overlayConsumesTouch(true));
        check("swipe ke atas menaikkan scrollY",
                WebScrollPolicy.scrollYAfterSwipe(100, -240, 5000)
                        == 340);
        check("swipe ke bawah menurunkan scrollY dijepit 0",
                WebScrollPolicy.scrollYAfterSwipe(100, 240, 5000) == 0);
        check("scrollY dijepit maksimum (scrollbar mentok)",
                WebScrollPolicy.scrollYAfterSwipe(4900, -400, 5000)
                        == 5000);
        check("parent dilarang intercept saat DOWN/MOVE",
                WebScrollPolicy.disallowParentIntercept(true)
                        && !WebScrollPolicy.disallowParentIntercept(false));
        check("long-press seleksi lolos overlay visual",
                WebScrollPolicy.longPressSelectionAllowed(true, false)
                        && !WebScrollPolicy.longPressSelectionAllowed(
                                true, true)
                        && WebScrollPolicy.longPressSelectionAllowed(
                                false, true));
        check("sheet maks 85dvh",
                WebScrollPolicy.SHEET_MAX_DVH_PERCENT == 85
                        && WebScrollPolicy.sheetMaxHeightPx(2000) == 1700);
        System.out.println("WEB_SCROLL_TESTS_OK " + passed + "/" + passed);
    }
}

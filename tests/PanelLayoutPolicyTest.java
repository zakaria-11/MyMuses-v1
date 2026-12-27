package id.jek.museng;

/** JVM harness PanelLayoutPolicy (bug HP v4.3.1: panel menutupi
 *  bottom nav/keyboard, guard OFF tanpa peringatan, composer Tim
 *  tidak menempel keyboard). */
public class PanelLayoutPolicyTest {
    static int passed = 0;

    static void check(String name, boolean cond) {
        if (!cond) throw new AssertionError("FAIL: " + name);
        passed++;
        System.out.println("ok - " + name);
    }

    public static void main(String[] args) {
        // Layar 1080x2400, panel 880x1400, reserve nav 260.
        check("panel di atas bottom nav",
                PanelLayoutPolicy.clampY(1500, 1400, 2400, 260, 0)
                        == 2400 - 260 - 1400);
        check("panel di atas keyboard (IME menang atas nav)",
                PanelLayoutPolicy.clampY(1500, 1400, 2400, 260, 900)
                        == 2400 - 900 - 1400);
        check("posisi aman tidak digeser",
                PanelLayoutPolicy.clampY(300, 1400, 2400, 260, 0) == 300);
        check("panel lebih tinggi dari ruang menempel atas",
                PanelLayoutPolicy.clampY(500, 2200, 2400, 260, 900) == 0);
        check("y negatif dijepit 0",
                PanelLayoutPolicy.clampY(-50, 1400, 2400, 260, 0) == 0);
        check("x tidak keluar kanan",
                PanelLayoutPolicy.clampX(900, 880, 1080) == 200);
        check("x negatif dijepit 0",
                PanelLayoutPolicy.clampX(-10, 880, 1080) == 0);
        check("tinggi panel menyusut saat keyboard terbuka",
                PanelLayoutPolicy.maxPanelHeight(2400, 80, 260, 900,
                        1540, 600) == 2400 - 80 - 900);
        check("tinggi panel kena cap tanpa keyboard",
                PanelLayoutPolicy.maxPanelHeight(2400, 80, 260, 0,
                        1540, 600) == 1540);
        check("tinggi panel tidak di bawah minimum layak",
                PanelLayoutPolicy.maxPanelHeight(2400, 80, 260, 1900,
                        1540, 600) == 420);
        check("padding root = IME saat keyboard terbuka",
                PanelLayoutPolicy.rootBottomPadding(120, 900) == 900);
        check("padding root = nav bar saat keyboard tertutup",
                PanelLayoutPolicy.rootBottomPadding(120, 0) == 120);
        check("bottom nav sembunyi saat keyboard terbuka",
                !PanelLayoutPolicy.bottomNavVisible(900));
        check("bottom nav tampil saat keyboard tertutup",
                PanelLayoutPolicy.bottomNavVisible(0));
        check("matikan guard wajib konfirmasi",
                PanelLayoutPolicy.guardNeedsConfirm("guard", false));
        check("nyalakan guard tanpa konfirmasi",
                !PanelLayoutPolicy.guardNeedsConfirm("guard", true));
        check("otomasi lain tanpa konfirmasi",
                !PanelLayoutPolicy.guardNeedsConfirm("approve", false));
        check("guard OFF warna peringatan",
                PanelLayoutPolicy.guardWarning("OFF"));
        check("guard sebagian warna peringatan",
                PanelLayoutPolicy.guardWarning("sebagian"));
        check("guard ON tanpa peringatan",
                !PanelLayoutPolicy.guardWarning("ON"));
        check("dua ketuk dalam jendela berlaku",
                PanelLayoutPolicy.twoTapValid(1000, 4000, 6000));
        check("dua ketuk kedaluwarsa tidak berlaku",
                !PanelLayoutPolicy.twoTapValid(1000, 9000, 6000));
        check("dua ketuk belum di-arm tidak berlaku",
                !PanelLayoutPolicy.twoTapValid(0, 1000, 6000));
        check("IME target akhir dipakai saat terlihat",
                PanelLayoutPolicy.effectiveIme(true, 900) == 900);
        check("IME nol saat tidak terlihat walau animasi jalan",
                PanelLayoutPolicy.effectiveIme(false, 900) == 0);
        check("tinggi konten Web di atas keyboard",
                PanelLayoutPolicy.contentHeight(2400, 80, 900, 180,
                        false, 400) == 1420);
        check("tinggi konten lantai minimum tidak nol",
                PanelLayoutPolicy.contentHeight(2400, 80, 2300, 180,
                        true, 400) == 400);
        check("transisi IME tengah tidak diterapkan ulang",
                !PanelLayoutPolicy.imeTargetChanged(900, 900));
        check("target IME berubah diterapkan sekali",
                PanelLayoutPolicy.imeTargetChanged(0, 900)
                        && PanelLayoutPolicy.imeTargetChanged(900, 0));
        // v4.3.3: dedupe insets semua sisi, lebar density float,
        // chrome Web sembunyi saat keyboard, lantai WebView.
        long sig = PanelLayoutPolicy.insetsSignature(80, 0, 0, 120, 0);
        check("insets sama tidak berubah",
                !PanelLayoutPolicy.insetsChanged(sig, 80, 0, 0, 120, 0));
        check("cutout kiri berubah terdeteksi",
                PanelLayoutPolicy.insetsChanged(sig, 80, 40, 0, 120, 0));
        check("cutout kanan berubah terdeteksi",
                PanelLayoutPolicy.insetsChanged(sig, 80, 0, 40, 120, 0));
        check("bars atas berubah terdeteksi",
                PanelLayoutPolicy.insetsChanged(sig, 100, 0, 0, 120, 0));
        check("lebar panel density 2.625 benar",
                PanelLayoutPolicy.panelWidthDp(840, 2.625f) == 320);
        check("lebar panel density 1.5 benar",
                PanelLayoutPolicy.panelWidthDp(480, 1.5f) == 320);
        check("lebar panel density rusak aman",
                PanelLayoutPolicy.panelWidthDp(320, 0f) == 320);
        check("chrome Web sembunyi saat keyboard",
                !PanelLayoutPolicy.webChromeVisible(900)
                        && PanelLayoutPolicy.webChromeVisible(0));
        check("lantai WebView positif",
                PanelLayoutPolicy.MIN_WEB_HEIGHT_DP >= 120);
        check("bubble clamp cadangan nav",
                PanelLayoutPolicy.clampY(2300, 192, 2400, 288, 0)
                        == 2400 - 288 - 192);
        check("panel ringkas maks 55 persen layar",
                PanelLayoutPolicy.PANEL_MAX_HEIGHT_PERCENT == 55
                        && PanelLayoutPolicy.panelCapPx(2400) == 1320);
        check("bubble maks 52dp",
                PanelLayoutPolicy.BUBBLE_SIZE_DP <= 52);
        check("bubble snap tepi separuh sembunyi",
                PanelLayoutPolicy.snapBubbleX(10, 156, 1080) == -78
                        && PanelLayoutPolicy.snapBubbleX(900, 156, 1080)
                                == 1080 - 78);
        System.out.println("PANEL_LAYOUT_TESTS_OK " + passed + "/" + passed);
    }
}

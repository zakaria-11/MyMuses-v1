package id.jek.museng;

public class WebLoadPolicyTest {
    static int passed;
    static void check(String n, boolean c) {
        if (!c) throw new AssertionError("FAIL: " + n);
        passed++; System.out.println("ok - " + n);
    }
    public static void main(String[] args) {
        check("muat pertama skeleton penuh",
                WebLoadPolicy.decide(false, 40, false, 100)
                        == WebLoadPolicy.Mode.FIRST_LOAD
                        && WebLoadPolicy.skeletonVisible(
                                WebLoadPolicy.Mode.FIRST_LOAD));
        check("reload tanpa skeleton, progress saja",
                WebLoadPolicy.decide(true, 40, false, 100)
                        == WebLoadPolicy.Mode.RELOADING
                        && !WebLoadPolicy.skeletonVisible(
                                WebLoadPolicy.Mode.RELOADING)
                        && WebLoadPolicy.progressVisible(
                                WebLoadPolicy.Mode.RELOADING, 40));
        check("selesai siap",
                WebLoadPolicy.decide(true, 100, false, 100)
                        == WebLoadPolicy.Mode.READY);
        check("error retry tampil",
                WebLoadPolicy.decide(true, 40, true, 100)
                        == WebLoadPolicy.Mode.ERROR
                        && WebLoadPolicy.retryVisible(
                                WebLoadPolicy.Mode.ERROR));
        check("timeout 12dtk error",
                WebLoadPolicy.decide(false, 40, false, 12_000)
                        == WebLoadPolicy.Mode.ERROR);
        check("sebelum timeout bukan error",
                WebLoadPolicy.decide(false, 40, false, 11_999)
                        == WebLoadPolicy.Mode.FIRST_LOAD);
        check("retry wrap 160-240",
                WebLoadPolicy.retryWidthDp(100) == 160
                        && WebLoadPolicy.retryWidthDp(200) == 200
                        && WebLoadPolicy.retryWidthDp(900) == 240);
        check("z-order naik satu modal",
                WebLoadPolicy.Z_WEB < WebLoadPolicy.Z_SKELETON
                        && WebLoadPolicy.Z_SKELETON
                                < WebLoadPolicy.Z_BUBBLE
                        && WebLoadPolicy.Z_SCRIM
                                < WebLoadPolicy.Z_DOCK
                        && WebLoadPolicy.Z_DOCK
                                < WebLoadPolicy.Z_SHEET
                        && WebLoadPolicy.Z_SHEET
                                < WebLoadPolicy.Z_DIALOG);
        check("ganti akun skeleton paksa walau committed",
                WebLoadPolicy.decide(true, 40, false, 100, true)
                        == WebLoadPolicy.Mode.ACCOUNT_SWITCH
                        && WebLoadPolicy.skeletonVisible(
                                WebLoadPolicy.Mode.ACCOUNT_SWITCH));
        check("reload sama tanpa skeleton",
                !WebLoadPolicy.skeletonVisible(WebLoadPolicy.decide(
                        true, 40, false, 100, false)));
        check("sheet cap 70/520",
                WebLoadPolicy.sheetHeightDp(800) == 520
                && WebLoadPolicy.sheetHeightDp(600) == 420
                && WebLoadPolicy.SHEET_MAX_PERCENT == 70);
        System.out.println("WebLoadPolicyTest "+ + passed + "/"
                + passed + " passed");
    }
}

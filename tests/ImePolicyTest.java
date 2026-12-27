package id.jek.museng;

/** Target keyboard tanpa API insets maksimum (crash v4.3.3). */
public class ImePolicyTest {
    static int passed, failed;
    static void check(String name, boolean cond) {
        if (cond) passed++;
        else { failed++; System.out.println("FAIL " + name); }
    }
    public static void main(String[] args) {
        check("upperBound animasi jadi target",
                ImePolicy.animationTarget(900, 700) == 900);
        check("upperBound kosong pakai cache orientasi",
                ImePolicy.animationTarget(0, 700) == 700);
        check("upperBound+cache kosong nol",
                ImePolicy.animationTarget(0, 0) == 0);
        check("apply tanpa animasi pakai cache anti-flicker",
                ImePolicy.applyTarget(true, 300, 900, 0) == 900);
        check("apply target berjalan tidak mundur per frame",
                ImePolicy.applyTarget(true, 300, 900, 900) == 900);
        check("apply tanpa cache pakai nilai terlihat",
                ImePolicy.applyTarget(true, 640, 0, 0) == 640);
        check("keyboard tertutup target nol",
                ImePolicy.applyTarget(false, 900, 900, 900) == 0);
        check("settle koreksi beda besar",
                ImePolicy.settleCorrection(900, 760, 72) == 760);
        check("settle selisih kecil tetap terkoreksi ambang 2dp",
                ImePolicy.settleCorrection(900, 880,
                        ImePolicy.settleThresholdPx(3f)) == 880);
        check("ambang settle kecil bukan 24dp",
                ImePolicy.SETTLE_THRESHOLD_DP <= 4f
                        && ImePolicy.settleThresholdPx(3f) == 6);
        check("settle tertutup selalu nol",
                ImePolicy.settleCorrection(900, 0, 72) == 0);
        check("settle tanpa target pakai nilai akhir",
                ImePolicy.settleCorrection(0, 760, 72) == 760);
        check("cache hanya nilai positif terbukti",
                ImePolicy.cacheUpdate(700, 900) == 900
                        && ImePolicy.cacheUpdate(700, 0) == 700);
        check("indeks cache orientasi",
                ImePolicy.orientationIndex(false) == 0
                        && ImePolicy.orientationIndex(true) == 1);
        check("settle 160ms", ImePolicy.SETTLE_MS == 160L);
        check("kunci cache split-screen beda layar penuh",
                !ImePolicy.cacheKey(false, 1080, 2400, 3f)
                        .equals(ImePolicy.cacheKey(
                                false, 1080, 1200, 3f)));
        check("kunci cache floating beda orientasi sama",
                !ImePolicy.cacheKey(true, 2400, 1080, 3f)
                        .equals(ImePolicy.cacheKey(
                                true, 1200, 800, 3f)));
        check("kunci cache sama untuk window sama",
                ImePolicy.cacheKey(false, 1080, 2400, 3f)
                        .equals(ImePolicy.cacheKey(
                                false, 1070, 2390, 3f)));
        check("generasi lama tidak menimpa baru",
                ImePolicy.isCurrentGeneration(2, 2)
                        && !ImePolicy.isCurrentGeneration(1, 2)
                        && !ImePolicy.isCurrentGeneration(0, 0));
        check("emit hanya bila nilai berubah",
                !ImePolicy.shouldEmit(900, 900, false, false)
                        && ImePolicy.shouldEmit(900, 880, false, false)
                        && ImePolicy.shouldEmit(900, 900, true, false)
                        && ImePolicy.shouldEmit(0, 0, false, true));
        System.out.println("ImePolicyTest " + passed + "/"
                + (passed + failed));
        if (failed > 0) System.exit(1);
    }
}

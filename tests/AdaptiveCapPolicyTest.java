package id.jek.museng;

/** Cap sesi adaptif RAM v4.4.0: hanya menurunkan, lantai
 *  diskusi, kompatibilitas 1, RAM tak dikenal = preset,
 *  histeresis anti osilasi. */
public class AdaptiveCapPolicyTest {
    static int passed, failed;
    static void check(String name, boolean cond) {
        if (cond) passed++;
        else { failed++; System.out.println("FAIL " + name); }
    }
    public static void main(String[] args) {
        long gb = AdaptiveCapPolicy.GB;
        check("RAM 2GB cap 2", AdaptiveCapPolicy.capForTotalRam(2 * gb) == 2);
        check("RAM 4GB cap 3", AdaptiveCapPolicy.capForTotalRam(4 * gb) == 3);
        check("RAM 6GB cap 5", AdaptiveCapPolicy.capForTotalRam(6 * gb) == 5);
        check("RAM 12GB cap 8", AdaptiveCapPolicy.capForTotalRam(12 * gb) == 8);
        check("RAM tak dikenal cap 0",
                AdaptiveCapPolicy.capForTotalRam(0) == 0
                        && AdaptiveCapPolicy.capForTotalRam(-1) == 0);
        check("lowRam menurunkan cap",
                AdaptiveCapPolicy.deviceCap(8 * gb, true, 512, false) == 2);
        check("memoryClass kecil menurunkan cap",
                AdaptiveCapPolicy.deviceCap(8 * gb, false, 192, false) == 2
                        && AdaptiveCapPolicy.deviceCap(
                                8 * gb, false, 256, false) == 3);
        check("tekanan RAM turun satu, lantai 2",
                AdaptiveCapPolicy.deviceCap(4 * gb, false, 512, true) == 2
                        && AdaptiveCapPolicy.deviceCap(
                                2 * gb, false, 512, true) == 2);
        check("histeresis masuk di bawah 350MB",
                AdaptiveCapPolicy.lowPressure(false, 300L * 1024 * 1024));
        check("histeresis bertahan di pita tengah",
                AdaptiveCapPolicy.lowPressure(true, 450L * 1024 * 1024)
                        && !AdaptiveCapPolicy.lowPressure(
                                false, 450L * 1024 * 1024));
        check("histeresis keluar di atas 550MB",
                !AdaptiveCapPolicy.lowPressure(true, 600L * 1024 * 1024));
        check("avail tak dikenal tidak mengubah keadaan",
                AdaptiveCapPolicy.lowPressure(true, 0)
                        && !AdaptiveCapPolicy.lowPressure(false, 0));
        check("efektif hanya menurunkan preset",
                AdaptiveCapPolicy.effectiveCap(8, 3, true) == 3
                        && AdaptiveCapPolicy.effectiveCap(2, 8, true) == 2
                        && AdaptiveCapPolicy.effectiveCap(3, 3, true) == 3);
        check("lantai diskusi 2 akun",
                AdaptiveCapPolicy.effectiveCap(8, 1, true) == 2);
        check("preset 1 tetap 1 tidak dinaikkan lantai",
                AdaptiveCapPolicy.effectiveCap(1, 8, true) == 1);
        check("mode kompatibilitas tetap 1",
                AdaptiveCapPolicy.effectiveCap(8, 8, false) == 1
                        && AdaptiveCapPolicy.effectiveCap(8, 0, false) == 1);
        check("RAM tak dikenal kembali preset",
                AdaptiveCapPolicy.effectiveCap(5, 0, true) == 5);
        check("isClamped jujur",
                AdaptiveCapPolicy.isClamped(8, 3, true)
                        && !AdaptiveCapPolicy.isClamped(3, 3, true)
                        && !AdaptiveCapPolicy.isClamped(8, 3, false)
                        && !AdaptiveCapPolicy.isClamped(5, 0, true));
        System.out.println("AdaptiveCapPolicyTest " + passed + "/"
                + (passed + failed));
        if (failed > 0) System.exit(1);
    }
}

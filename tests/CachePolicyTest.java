package id.jek.museng;

/** Batas cache otomatis aman v4.4.0. */
public class CachePolicyTest {
    static int passed, failed;
    static void check(String name, boolean cond) {
        if (cond) passed++;
        else { failed++; System.out.println("FAIL " + name); }
    }
    public static void main(String[] args) {
        long mb = 1024L * 1024L;
        check("ruang tak dikenal default 150MB",
                CachePolicy.limitBytes(0) == 150 * mb);
        check("ruang kecil dijepit minimum 50MB",
                CachePolicy.limitBytes(1024L * mb) == 50 * mb);
        check("ruang 10GiB batas 2% = 204,8MiB",
                CachePolicy.limitBytes(10L * 1024 * mb)
                        == 10L * 1024 * mb / 50L);
        check("ruang besar dijepit maksimum 300MB",
                CachePolicy.limitBytes(256L * 1024 * mb) == 300 * mb);
        check("bersih hanya melewati batas",
                CachePolicy.shouldClean(151 * mb, 150 * mb)
                        && !CachePolicy.shouldClean(150 * mb, 150 * mb)
                        && !CachePolicy.shouldClean(10 * mb, 0));
        check("pemeriksaan otomatis berjeda 6 jam",
                CachePolicy.autoCheckDue(0, 1000)
                        && !CachePolicy.autoCheckDue(1000, 1000 + 60_000)
                        && CachePolicy.autoCheckDue(1000,
                                1000 + CachePolicy.AUTO_CHECK_INTERVAL_MS));
        check("terbebas tidak negatif",
                CachePolicy.freedBytes(100, 30) == 70
                        && CachePolicy.freedBytes(30, 100) == 0);
        System.out.println("CachePolicyTest " + passed + "/"
                + (passed + failed));
        if (failed > 0) System.exit(1);
    }
}

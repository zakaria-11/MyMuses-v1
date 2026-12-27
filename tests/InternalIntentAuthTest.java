package id.jek.museng;

/**
 * JVM harness token intent internal (audit HIGH v4.3.0).
 * Logika murni saja; penyimpanan token Android tidak diuji di JVM.
 */
public class InternalIntentAuthTest {
    static int passed = 0;

    static void check(String name, boolean cond) {
        if (!cond) throw new AssertionError("FAIL: " + name);
        passed++;
        System.out.println("ok - " + name);
    }

    public static void main(String[] args) {
        String token = "0123456789abcdef0123456789abcdef"
                + "0123456789abcdef0123456789abcdef";
        check("token valid diterima",
                InternalIntentAuth.isValidToken(token, token));
        check("tanpa token ditolak",
                !InternalIntentAuth.isValidToken(null, token));
        check("token kosong ditolak",
                !InternalIntentAuth.isValidToken("", token));
        check("token salah ditolak",
                !InternalIntentAuth.isValidToken(
                        "ffffffffffffffffffffffffffffffff"
                                + "ffffffffffffffffffffffffffffffff",
                        token));
        check("token terpotong ditolak",
                !InternalIntentAuth.isValidToken(
                        token.substring(0, 32), token));

        // Gerbang: extra internal tanpa token valid diabaikan total.
        check("approve_all tanpa token tidak jalan",
                !InternalIntentAuth.shouldHandle(true, false));
        check("openAccountId tanpa token diabaikan",
                !InternalIntentAuth.shouldHandle(true, false));
        check("fillText tanpa token diabaikan",
                !InternalIntentAuth.shouldHandle(true, false));
        check("extra internal token valid jalan",
                InternalIntentAuth.shouldHandle(true, true));
        check("intent launcher biasa tetap jalan",
                InternalIntentAuth.shouldHandle(false, false));

        // Rotasi per proses (v4.3.1): token proses baru beda,
        // token lama tidak berlaku, token baru berlaku.
        String prosesA = InternalIntentAuth.processToken();
        check("token proses stabil dalam proses yang sama",
                prosesA.equals(InternalIntentAuth.processToken()));
        check("token proses 64 hex",
                prosesA.length() == 64
                        && prosesA.matches("[0-9a-f]+"));
        String prosesB = InternalIntentAuth.rotateForNewProcess();
        check("token berganti di proses baru",
                !prosesA.equals(prosesB));
        check("token lama tidak berlaku setelah rotasi",
                !InternalIntentAuth.isValidToken(
                        prosesA, InternalIntentAuth.processToken()));
        check("token baru berlaku",
                InternalIntentAuth.isValidToken(
                        prosesB, InternalIntentAuth.processToken()));
        String prosesC = InternalIntentAuth.rotateForNewProcess();
        check("rotasi berikutnya token B ikut mati",
                !InternalIntentAuth.isValidToken(
                        prosesB, InternalIntentAuth.processToken())
                        && InternalIntentAuth.isValidToken(
                                prosesC,
                                InternalIntentAuth.processToken()));

        System.out.println("INTERNAL_INTENT_AUTH_TESTS_OK "
                + passed + "/" + passed);
    }
}

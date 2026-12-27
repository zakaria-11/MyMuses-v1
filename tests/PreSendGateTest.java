package id.jek.museng;

/**
 * JVM harness PreSendGate (gerbang pra-kirim fail-closed v4.3.0).
 * Run: javac -encoding UTF-8 -d /tmp/gate-test \
 *   app/src/main/java/id/jek/museng/PreSendGate.java \
 *   tests/PreSendGateTest.java && \
 *   java -cp /tmp/gate-test id.jek.museng.PreSendGateTest
 */
public class PreSendGateTest {
    static int passed = 0;

    static void check(String name, boolean cond) {
        if (!cond) throw new AssertionError("FAIL: " + name);
        passed++;
        System.out.println("ok - " + name);
    }

    static PreSendGate.Signals healthy() {
        PreSendGate.Signals s = new PreSendGate.Signals();
        s.accountExists = true;
        s.loginVerified = true;
        s.needsLogin = false;
        s.guardSensitiveOn = true;
        s.slotAvailable = true;
        s.probeKnown = true;
        s.composerPresent = true;
        s.composerEmpty = true;
        s.sensitiveCard = false;
        s.working = false;
        s.pendingApproval = false;
        return s;
    }

    public static void main(String[] args) {
        // Sehat: lolos di semua aksi dan fase.
        for (PreSendGate.Action a : PreSendGate.Action.values()) {
            check(a + " PRE sehat lolos", PreSendGate.evaluate(
                    a, PreSendGate.Phase.PRE, healthy()).pass);
            check(a + " IN_PAGE sehat lolos", PreSendGate.evaluate(
                    a, PreSendGate.Phase.IN_PAGE, healthy()).pass);
        }

        // Fail-closed: sinyal null / akun hilang.
        check("sinyal null gagal", !PreSendGate.evaluate(
                PreSendGate.Action.BROADCAST,
                PreSendGate.Phase.PRE, null).pass);
        PreSendGate.Signals s = healthy();
        s.accountExists = false;
        check("akun hilang gagal", !PreSendGate.evaluate(
                PreSendGate.Action.BROADCAST,
                PreSendGate.Phase.PRE, s).pass);

        // Login: perlu login dan belum terbukti sama-sama gagal.
        s = healthy(); s.needsLogin = true; s.loginVerified = false;
        PreSendGate.Result r = PreSendGate.evaluate(
                PreSendGate.Action.DISCUSSION,
                PreSendGate.Phase.PRE, s);
        check("perlu login gagal + alasan", !r.pass
                && r.reasonText().contains("perlu login"));
        s = healthy(); s.loginVerified = false;
        check("login belum terbukti gagal (fail-closed)",
                !PreSendGate.evaluate(PreSendGate.Action.APPROVE_ALL,
                        PreSendGate.Phase.PRE, s).pass);

        // Guard sensitif mati: gagal di semua aksi.
        for (PreSendGate.Action a : PreSendGate.Action.values()) {
            s = healthy(); s.guardSensitiveOn = false;
            check(a + " guard mati gagal", !PreSendGate.evaluate(
                    a, PreSendGate.Phase.PRE, s).pass);
        }

        // Slot sesi penuh: gagal PRE, tidak membuang akun bekerja.
        s = healthy(); s.slotAvailable = false;
        r = PreSendGate.evaluate(PreSendGate.Action.BROADCAST,
                PreSendGate.Phase.PRE, s);
        check("slot penuh gagal + alasan", !r.pass
                && r.reasonText().contains("slot sesi penuh"));

        // IN_PAGE: probe tidak menjawab = gagal, bukan lanjut buta.
        s = healthy(); s.probeKnown = false;
        check("probe tak dikenal gagal", !PreSendGate.evaluate(
                PreSendGate.Action.BROADCAST,
                PreSendGate.Phase.IN_PAGE, s).pass);

        // Composer: tidak ada / berisi draf = gagal kirim.
        s = healthy(); s.composerPresent = false;
        check("composer hilang gagal", !PreSendGate.evaluate(
                PreSendGate.Action.BROADCAST,
                PreSendGate.Phase.IN_PAGE, s).pass);
        s = healthy(); s.composerEmpty = false;
        r = PreSendGate.evaluate(PreSendGate.Action.DISCUSSION,
                PreSendGate.Phase.IN_PAGE, s);
        check("draf tidak ditimpa", !r.pass
                && r.reasonText().contains("draf"));

        // Sedang bekerja / kartu izin: diskusi menunggu manual.
        s = healthy(); s.working = true;
        check("bekerja gagal kirim", !PreSendGate.evaluate(
                PreSendGate.Action.BROADCAST,
                PreSendGate.Phase.IN_PAGE, s).pass);
        s = healthy(); s.pendingApproval = true;
        check("diskusi + kartu izin gagal", !PreSendGate.evaluate(
                PreSendGate.Action.DISCUSSION,
                PreSendGate.Phase.IN_PAGE, s).pass);

        // Setujui-semua: kartu sensitif gagal, composer tidak relevan.
        s = healthy(); s.sensitiveCard = true;
        r = PreSendGate.evaluate(PreSendGate.Action.APPROVE_ALL,
                PreSendGate.Phase.IN_PAGE, s);
        check("kartu sensitif dilewati", !r.pass
                && r.reasonText().contains("sensitif"));
        s = healthy(); s.composerPresent = false; s.composerEmpty = false;
        check("approve tidak butuh composer", PreSendGate.evaluate(
                PreSendGate.Action.APPROVE_ALL,
                PreSendGate.Phase.IN_PAGE, s).pass);

        // Banyak kegagalan dilaporkan sekaligus.
        s = healthy();
        s.needsLogin = true; s.loginVerified = false;
        s.guardSensitiveOn = false; s.slotAvailable = false;
        r = PreSendGate.evaluate(PreSendGate.Action.BROADCAST,
                PreSendGate.Phase.PRE, s);
        check("tiga alasan sekaligus", !r.pass && r.reasons.size() == 3);

        System.out.println("PRE_SEND_GATE_TESTS_OK " + passed + "/" + passed);
    }
}

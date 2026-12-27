package id.jek.museng;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * JVM harness for SessionPoolPolicy (HUB v4.1.0).
 * Run: javac -d /tmp/spp-test app/src/main/java/id/jek/museng/SessionPoolPolicy.java \
 *        tests/SessionPoolPolicyTest.java && java -cp /tmp/spp-test id.jek.museng.SessionPoolPolicyTest
 * (test lives in the same package: policy is package-private)
 */
public class SessionPoolPolicyTest {
    static int passed = 0;

    static void check(String name, boolean cond) {
        if (!cond) throw new AssertionError("FAIL: " + name);
        passed++;
        System.out.println("ok - " + name);
    }

    static Set<String> set(String... ids) {
        return new HashSet<>(Arrays.asList(ids));
    }

    public static void main(String[] args) {
        // Presets & migration of legacy stepper values (1..5).
        check("preset Hemat=2", SessionPoolPolicy.PRESETS[0] == 2);
        check("preset Seimbang=3 default", SessionPoolPolicy.DEFAULT == 3);
        check("preset Maks=8", SessionPoolPolicy.PRESETS[3] == 8);
        check("legacy 1 valid", SessionPoolPolicy.clamp(1) == 1);
        check("legacy 4 valid", SessionPoolPolicy.clamp(4) == 4);
        check("legacy 4 bukan preset", SessionPoolPolicy.presetIndex(4) == -1);
        check("clamp atas 8", SessionPoolPolicy.clamp(99) == 8);
        check("clamp bawah 1", SessionPoolPolicy.clamp(0) == 1);
        check("peringatan RAM di 5", SessionPoolPolicy.needsRamWarning(5));
        check("tanpa peringatan di 3", !SessionPoolPolicy.needsRamWarning(3));

        // Batas 2 dengan 5 akun: hanya 2 sesi hidup, eviction LRU idle.
        List<String> five = Arrays.asList("a1", "a2", "a3", "a4", "a5");
        List<String> victims = SessionPoolPolicy.evictionVictims(five, set(), 2);
        check("batas2/5akun buang 3 LRU", victims.equals(Arrays.asList("a1", "a2", "a3")));

        // Akun bekerja tidak pernah terbuang.
        victims = SessionPoolPolicy.evictionVictims(five, set("a1", "a2"), 2);
        check("bekerja a1,a2 selamat", victims.equals(Arrays.asList("a3", "a4", "a5")));

        // Semua slot bekerja -> pool boleh di atas batas, tidak ada korban.
        victims = SessionPoolPolicy.evictionVictims(
                Arrays.asList("a1", "a2", "a3"), set("a1", "a2", "a3"), 2);
        check("semua bekerja: nol korban", victims.isEmpty());

        // Admission: slot kosong / korban idle / antre.
        check("slot kosong diterima",
                SessionPoolPolicy.canAdmit(Arrays.asList("a1"), set("a1"), 3, "a2"));
        check("tab sudah ada diterima",
                SessionPoolPolicy.canAdmit(Arrays.asList("a1", "a2"), set("a1", "a2"), 2, "a1"));
        check("korban idle ada -> diterima",
                SessionPoolPolicy.canAdmit(Arrays.asList("a1", "a2"), set("a2"), 2, "a3"));
        check("semua bekerja -> antre (ditolak sopan)",
                !SessionPoolPolicy.canAdmit(Arrays.asList("a1", "a2"), set("a1", "a2"), 2, "a3"));
        check("batas8 penuh bekerja -> antre",
                !SessionPoolPolicy.canAdmit(
                        Arrays.asList("a1","a2","a3","a4","a5","a6","a7","a8"),
                        set("a1","a2","a3","a4","a5","a6","a7","a8"), 8, "a9"));

        // Warming slots.
        check("freeSlots 3-1=2", SessionPoolPolicy.freeSlots(1, 3) == 2);
        check("freeSlots tidak negatif", SessionPoolPolicy.freeSlots(5, 3) == 0);

        // Audit v4.3.0: satu aturan proteksi eviction + trim.
        java.util.List<String> none = Arrays.asList();
        check("proteksi aktif", SessionPoolPolicy.isProtected(
                "a1", "a1", none, none, none, none, none, null));
        check("proteksi bekerja", SessionPoolPolicy.isProtected(
                "a2", "a1", Arrays.asList("a2"), none, none, none, none, null));
        check("proteksi diskusi", SessionPoolPolicy.isProtected(
                "a3", "a1", none, Arrays.asList("a3"), none, none, none, null));
        check("proteksi broadcast sisa", SessionPoolPolicy.isProtected(
                "a4", "a1", none, none, Arrays.asList("a4"), none, none, null));
        check("proteksi approve-all sisa", SessionPoolPolicy.isProtected(
                "a5", "a1", none, none, none, Arrays.asList("a5"), none, null));
        check("proteksi warm-up antrean", SessionPoolPolicy.isProtected(
                "a6", "a1", none, none, none, none, Arrays.asList("a6"), null));
        check("proteksi pending-fill", SessionPoolPolicy.isProtected(
                "a7", "a1", none, none, none, none, none, "a7"));
        check("idle tidak terproteksi", !SessionPoolPolicy.isProtected(
                "a8", "a1", none, none, none, none, none, null));

        // v4.4.0: tab ber-otomasi idle dibuang paling akhir,
        // bukan protected mutlak.
        check("korban non-otomasi dulu walau otomasi lebih LRU",
                SessionPoolPolicy.evictionVictims(
                        Arrays.asList("auto1", "idle1", "idle2"),
                        set(), set("auto1"), 2)
                        .equals(Arrays.asList("idle1")));
        check("otomasi tetap korban bila semua ber-otomasi",
                SessionPoolPolicy.evictionVictims(
                        Arrays.asList("auto1", "auto2", "auto3"),
                        set(), set("auto1", "auto2", "auto3"), 2)
                        .equals(Arrays.asList("auto1")));
        check("urutan korban: idle LRU lalu otomasi LRU",
                SessionPoolPolicy.evictionVictims(
                        Arrays.asList("auto1", "idle1", "auto2", "idle2"),
                        set(), set("auto1", "auto2"), 1)
                        .equals(Arrays.asList("idle1", "idle2", "auto1")));
        check("protected tidak dibuang walau pool di atas cap",
                SessionPoolPolicy.evictionVictims(
                        Arrays.asList("work1", "work2", "idle1"),
                        set("work1", "work2"), set("idle1"), 1)
                        .equals(Arrays.asList("idle1")));

        System.out.println("SESSION_POOL_TESTS_OK " + passed + "/" + passed);
    }
}

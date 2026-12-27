package id.jek.museng;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * JVM harness HubPolicy (HUB panel v4.3.0): 100 akun dummy,
 * filter/urutan/hitungan/antrean/warming/perpindahan/gelembung.
 * Run: javac -d /tmp/hub-test app/src/main/java/id/jek/museng/HubPolicy.java \
 *        tests/HubPolicyTest.java && java -cp /tmp/hub-test id.jek.museng.HubPolicyTest
 */
public class HubPolicyTest {
    static int passed = 0;

    static void check(String name, boolean cond) {
        if (!cond) throw new AssertionError("FAIL: " + name);
        passed++;
        System.out.println("ok - " + name);
    }

    static HubPolicy.Panel panel(String id, String name, long last,
                                 boolean loaded, boolean auth,
                                 boolean needs, boolean working,
                                 boolean pending, int queue,
                                 boolean warming) {
        return new HubPolicy.Panel(id, name, "", 0, last, loaded, auth,
                needs, working, pending, queue, warming, false, "");
    }

    public static void main(String[] args) {
        // 100 akun dummy: 3 izin menunggu, 5 bekerja, 2 perlu login,
        // 4 antre, 1 warming, 10 online, 75 tidur. Sesi termuat
        // hanya yang online/bekerja/izin (18), bukan 100 WebView.
        List<HubPolicy.Panel> all = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            String id = "a" + i;
            String name = "Akun " + i;
            long last = 1_000_000L - i * 1000L;
            if (i < 3) {
                all.add(panel(id, name, last, true, true, false, false,
                        true, 0, false));
            } else if (i < 8) {
                all.add(panel(id, name, last, true, true, false, true,
                        false, 0, false));
            } else if (i < 10) {
                all.add(panel(id, name, last, false, false, true, false,
                        false, 0, false));
            } else if (i < 14) {
                all.add(panel(id, name, last, false, true, false, false,
                        false, i - 9, false));
            } else if (i == 14) {
                all.add(panel(id, name, last, false, true, false, false,
                        false, 0, true));
            } else if (i < 25) {
                all.add(panel(id, name, last, true, true, false, false,
                        false, 0, false));
            } else {
                all.add(panel(id, name, last, false, true, false, false,
                        false, 0, false));
            }
        }
        check("100 panel", all.size() == 100);

        HubPolicy.Counts c = HubPolicy.counts(all);
        check("total 100", c.total == 100);
        check("izin menunggu 3", c.pending == 3);
        check("bekerja 5", c.working == 5);
        check("perlu login 2", c.needsLogin == 2);
        check("antre 4", c.queued == 4);
        check("warming 1", c.warming == 1);
        check("tidur 75", c.sleeping == 75);
        // Online jujur: termuat+login = 3 izin + 5 bekerja + 10 online.
        check("online jujur 18/100", c.online == 18);
        check("kapasitas 100/100",
                "100/100".equals(HubPolicy.capacityLabel(100)));
        check("kapasitas 51/100",
                "51/100".equals(HubPolicy.capacityLabel(51)));

        // Urutan: izin, bekerja, perlu login, antre, warming,
        // online, tidur; di dalam grup aktif terakhir dulu.
        List<HubPolicy.Panel> sorted =
                HubPolicy.visible(all, HubPolicy.Filter.ALL, "");
        check("urut semua 100", sorted.size() == 100);
        check("izin di paling atas",
                sorted.get(0).status() == HubPolicy.Status.PENDING
                        && sorted.get(2).status()
                                == HubPolicy.Status.PENDING);
        check("bekerja setelah izin",
                sorted.get(3).status() == HubPolicy.Status.WORKING
                        && sorted.get(7).status()
                                == HubPolicy.Status.WORKING);
        check("perlu login berikutnya",
                sorted.get(8).status() == HubPolicy.Status.NEEDS_LOGIN);
        check("antre urut posisi",
                sorted.get(10).queuePos == 1
                        && sorted.get(13).queuePos == 4);
        check("warming setelah antre",
                sorted.get(14).status() == HubPolicy.Status.WARMING);
        check("online setelah warming",
                sorted.get(15).status() == HubPolicy.Status.ONLINE);
        check("tidur paling bawah",
                sorted.get(99).status() == HubPolicy.Status.SLEEPING);
        check("daftar masukan tidak berubah urutannya",
                all.get(0).id.equals("a0") && all.get(99).id.equals("a99"));

        // Filter chip.
        check("filter online 18",
                HubPolicy.visible(all, HubPolicy.Filter.ONLINE, "")
                        .size() == 18);
        check("filter bekerja 5",
                HubPolicy.visible(all, HubPolicy.Filter.WORKING, "")
                        .size() == 5);
        check("filter tidur 75",
                HubPolicy.visible(all, HubPolicy.Filter.SLEEPING, "")
                        .size() == 75);
        check("filter izin 3",
                HubPolicy.visible(all, HubPolicy.Filter.PENDING, "")
                        .size() == 3);

        // Pencarian nama (tidak peka huruf) + gabungan filter.
        check("cari 'akun 9' ketemu Akun 9 + 90..99",
                HubPolicy.visible(all, HubPolicy.Filter.ALL, "akun 9")
                        .size() == 11);
        check("cari + filter tidur",
                HubPolicy.visible(all, HubPolicy.Filter.SLEEPING,
                        "Akun 9").size() == 10);
        check("cari kosong hasil nol",
                HubPolicy.visible(all, HubPolicy.Filter.ALL, "zzz")
                        .isEmpty());

        // Status jujur: tidur tidak online, termuat belum dicek
        // tidak diklaim online penuh.
        HubPolicy.Panel sleeping = panel("s", "S", 1, false, true,
                false, false, false, 0, false);
        check("tidur bukan online", !sleeping.online()
                && sleeping.status() == HubPolicy.Status.SLEEPING);
        HubPolicy.Panel unchecked = panel("u", "U", 1, true, false,
                false, false, false, 0, false);
        check("termuat belum dicek jujur",
                unchecked.status() == HubPolicy.Status.ONLINE_UNCHECKED
                        && !unchecked.online());
        check("label antre bernomor",
                "◐ Antre slot sesi #2".equals(
                        panel("q", "Q", 1, false, true, false, false,
                                false, 2, false).statusLabel()));

        // Posisi antrean dari urutan slot.
        Map<String, Integer> pos = HubPolicy.queuePositions(
                Arrays.asList("x", "y", "x", "z"));
        check("posisi antrean 1-based tanpa duplikat",
                pos.get("x") == 1 && pos.get("y") == 2
                        && pos.get("z") == 4 && pos.size() == 3);

        // Progres warming x/y terclamp jujur.
        check("warming 0/3", "0/3".equals(HubPolicy.warmProgress(0, 3)));
        check("warming 2/3", "2/3".equals(HubPolicy.warmProgress(2, 3)));
        check("warming tidak melebihi rencana",
                "3/3".equals(HubPolicy.warmProgress(9, 3)));

        // Perpindahan akun: aktif tidak dibuka ulang, tab parkir
        // langsung tampil, slot penuh antre (bekerja tak dibuang).
        check("pindah ke akun aktif = diam",
                HubPolicy.switchDecision(true, true, false)
                        == HubPolicy.SwitchDecision.ALREADY_ACTIVE);
        check("tab parkir langsung dibuka walau slot penuh",
                HubPolicy.switchDecision(false, true, false)
                        == HubPolicy.SwitchDecision.OPEN_NOW);
        check("slot tersedia dibuka",
                HubPolicy.switchDecision(false, false, true)
                        == HubPolicy.SwitchDecision.OPEN_NOW);
        check("slot penuh antre",
                HubPolicy.switchDecision(false, false, false)
                        == HubPolicy.SwitchDecision.QUEUE);

        // Gelembung akun: satu window, PIN memblokir, ketuk buka.
        HubPolicy.BubbleState b = new HubPolicy.BubbleState();
        check("gelembung awal tertutup", !b.panelOpen);
        check("ketuk bubble membuka panel", b.togglePanel());
        check("ketuk lagi menutup (tidak menumpuk)", !b.togglePanel());
        b.togglePanel();
        check("PIN terkunci: akun tidak ditampilkan",
                !b.canShowAccounts(true));
        check("PIN terkunci: ketuk akun ditolak + panel tutup",
                b.tapAccount("a1", true) == null && !b.panelOpen);
        b.togglePanel();
        check("ketuk gelembung membuka akun itu",
                "a7".equals(b.tapAccount("a7", false)));
        check("panel menutup setelah buka akun", !b.panelOpen);
        check("panel tertutup: ketuk diabaikan",
                b.tapAccount("a7", false) == null);

        // Strip Siap jujur (v4.3.3): tidur/belum dicek bukan siap.
        java.util.List<HubPolicy.Panel> stripPanels =
                new java.util.ArrayList<>();
        stripPanels.add(panel("s1", "S1", 5, true, true, false, false, false, 0, false));
        stripPanels.add(panel("s2", "S2", 4, true, true, false, false, true, 0, false));
        stripPanels.add(panel("s3", "S3", 3, false, false, true, false, false, 0, false));
        stripPanels.add(panel("s4", "S4", 2, false, true, false, false, false, 0, false));
        stripPanels.add(panel("s5", "S5", 1, true, false, false, false, false, 0, false));
        HubPolicy.Strip strip = HubPolicy.strip(stripPanels);
        check("strip siap hanya termuat+login tanpa izin",
                strip.ready == 1);
        check("strip perhatian izin+login", strip.attention == 2);
        check("strip izin menunggu", strip.pending == 1);
        check("strip sesi termuat", strip.sessions == 3);
        check("strip total", strip.total == 5);
        check("strip kosong aman",
                HubPolicy.strip(null).ready == 0);

        // Kecepatan kasar 100 akun: filter+urut jauh di bawah 50ms.
        long t0 = System.nanoTime();
        for (int i = 0; i < 200; i++) {
            HubPolicy.visible(all, HubPolicy.Filter.ALL, "akun");
        }
        long ms = (System.nanoTime() - t0) / 1_000_000;
        check("200x filter+urut 100 akun < 1000ms (" + ms + "ms)",
                ms < 1000);

        System.out.println("HUB_POLICY_TESTS_OK " + passed + "/" + passed);
    }
}

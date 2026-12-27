package id.jek.museng;

public class MotionPolicyTest {
    static int n;
    static void ok(boolean c, String m) {
        n++; if (!c) throw new AssertionError(m);
    }
    public static void main(String[] a) {
        ok(MotionPolicy.FAST_MS == 120 && MotionPolicy.BASE_MS == 200
                && MotionPolicy.LIFT_MS == 360
                && MotionPolicy.PULSE_MS == 1600, "durasi token");
        ok(MotionPolicy.staggerDelayMs(0, false) == 0, "stagger 0");
        ok(MotionPolicy.staggerDelayMs(3, false) == 105, "stagger 24ms");
        ok(MotionPolicy.staggerDelayMs(99, false) == 8 * 35,
                "stagger maks 8");
        ok(MotionPolicy.staggerDelayMs(3, true) == 0,
                "reduce mematikan stagger");
        ok(!MotionPolicy.entranceAllowed(true, true, false),
                "reduce entrance mati");
        ok(!MotionPolicy.entranceAllowed(false, false, false),
                "latar entrance mati");
        ok(!MotionPolicy.entranceAllowed(false, true, true),
                "keyboard entrance mati");
        ok(MotionPolicy.pulseAllowed(HubPolicy.Status.WORKING, 0, 3,
                false, true, false), "bekerja berdenyut");
        ok(MotionPolicy.pulseAllowed(HubPolicy.Status.WARMING, 2, 3,
                false, true, false), "memanaskan berdenyut");
        ok(!MotionPolicy.pulseAllowed(HubPolicy.Status.WORKING, 3, 3,
                false, true, false), "denyut maks cap sesi");
        ok(!MotionPolicy.pulseAllowed(HubPolicy.Status.ONLINE, 0, 3,
                false, true, false), "online tidak berdenyut");
        ok(!MotionPolicy.pulseAllowed(HubPolicy.Status.WORKING, 0, 3,
                true, true, false), "reduce denyut mati");
        ok(!MotionPolicy.pulseAllowed(HubPolicy.Status.WORKING, 0, 3,
                false, true, true), "keyboard denyut mati");
        ok(Math.abs(MotionPolicy.pulseAlpha(0f) - 0.75f) < 0.001f,
                "alpha denyut bawah");
        ok(Math.abs(MotionPolicy.pulseAlpha(1f) - 1f) < 0.001f,
                "alpha denyut atas");
        // Feed nyata: dedupe + batas.
        java.util.List<FeedPolicy.Event> f = FeedPolicy.add(
                null, "Akun A dibuka", 1);
        f = FeedPolicy.add(f, "Akun A dibuka", 2);
        ok(f.size() == 1, "feed dedupe beruntun");
        for (int i = 0; i < 20; i++) {
            f = FeedPolicy.add(f, "event " + i, i);
        }
        ok(f.size() == 21, "feed simpan sampai 50");
        ok(FeedPolicy.add(f, "  ", 9).size() == f.size(),
                "feed kosong ditolak");
        ok(MotionPolicy.shouldEnter("ACCOUNTS", "TEAM", false, 1f),
                "ganti layar entrance");
        ok(!MotionPolicy.shouldEnter("TEAM", "TEAM", false, 1f),
                "render data nol entrance ulang");
        ok(!MotionPolicy.shouldEnter("TEAM", "BROWSER", false, 1f),
                "browser dikecualikan");
        ok(!MotionPolicy.shouldEnter("ACCOUNTS", "TEAM", false, 0f),
                "duration scale 0 mati");
        ok(MotionPolicy.tabDirection(0, 2) == 1
                && MotionPolicy.tabDirection(2, 0) == -1
                && MotionPolicy.tabDirection(1, 1) == 0, "arah tab");
        // Angka strip = jendela menyala state sama (0/1/9 akun).
        for (int total : new int[]{0, 1, 9}) {
            java.util.List<HubPolicy.Panel> panels =
                    new java.util.ArrayList<>();
            for (int i = 0; i < total; i++) {
                panels.add(new HubPolicy.Panel("id" + i, "A" + i, "",
                        0, i, true, true, false, i == 0, false,
                        0, false, false, ""));
            }
            HubPolicy.Counts c = HubPolicy.counts(panels);
            int litOnline = 0, litWorking = 0;
            for (HubPolicy.Panel pp : panels) {
                if (pp.online()) litOnline++;
                if (pp.status() == HubPolicy.Status.WORKING) {
                    litWorking++;
                }
            }
            ok(c.online == litOnline && c.working == litWorking
                    && c.total == total,
                    "strip=jendela " + total + " akun");
        }
        System.out.println("MotionPolicyTest " + n + "/" + n);
    }
}

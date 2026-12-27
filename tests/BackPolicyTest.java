package id.jek.museng;

/** JVM harness BackPolicy (bug tombol kembali v4.3.0). */
public class BackPolicyTest {
    static int passed = 0;

    static void check(String name, boolean cond) {
        if (!cond) throw new AssertionError("FAIL: " + name);
        passed++;
        System.out.println("ok - " + name);
    }

    public static void main(String[] args) {
        // Inti bug: di layar akun kembali ke HUB, bukan riwayat chat.
        check("akun/Web -> HUB", BackPolicy.decide(false, false,
                false, false, BackPolicy.Screen.BROWSER)
                == BackPolicy.Decision.TO_HUB);
        check("overlay terbuka ditutup dulu", BackPolicy.decide(
                false, false, true, false, BackPolicy.Screen.BROWSER)
                == BackPolicy.Decision.CLOSE_OVERLAY);
        check("bilah cari ditutup dulu", BackPolicy.decide(
                false, false, false, true, BackPolicy.Screen.BROWSER)
                == BackPolicy.Decision.CLOSE_FIND);
        check("overlay menang atas bilah cari", BackPolicy.decide(
                false, false, true, true, BackPolicy.Screen.BROWSER)
                == BackPolicy.Decision.CLOSE_OVERLAY);
        check("HUB -> keluar normal", BackPolicy.decide(false, false,
                false, false, BackPolicy.Screen.TEAM)
                == BackPolicy.Decision.EXIT);
        check("Ruang Tim -> HUB dulu", BackPolicy.decide(false, false,
                false, false, BackPolicy.Screen.TEAM, false)
                == BackPolicy.Decision.TO_HUB);
        check("Akun -> keluar normal", BackPolicy.decide(false, false,
                false, false, BackPolicy.Screen.ACCOUNTS)
                == BackPolicy.Decision.EXIT);
        check("Prompt -> Akun", BackPolicy.decide(false, false,
                false, false, BackPolicy.Screen.PROMPTS)
                == BackPolicy.Decision.TO_ACCOUNTS);
        check("Setelan -> Akun", BackPolicy.decide(false, false,
                false, false, BackPolicy.Screen.SETTINGS)
                == BackPolicy.Decision.TO_ACCOUNTS);
        check("terkunci PIN diabaikan", BackPolicy.decide(false, true,
                false, false, BackPolicy.Screen.BROWSER)
                == BackPolicy.Decision.IGNORE_LOCKED);
        check("layar error selesai", BackPolicy.decide(true, false,
                false, false, BackPolicy.Screen.BROWSER)
                == BackPolicy.Decision.FINISH_CRASH);
        check("dock terbuka ditutup dulu", BackPolicy.decide(
                false, false, false, false,
                BackPolicy.Screen.BROWSER, true, true)
                == BackPolicy.Decision.CLOSE_DOCK);
        check("dock menang atas bilah cari", BackPolicy.decide(
                false, false, false, true,
                BackPolicy.Screen.BROWSER, true, true)
                == BackPolicy.Decision.CLOSE_DOCK);
        check("menu gelembung tutup sebelum riwayat",
                BackPolicy.decide(false,false,false,false,
                BackPolicy.Screen.BROWSER,true,true,true)
                == BackPolicy.Decision.CLOSE_DOCK);
        check("riwayat Web sebelum HUB", BackPolicy.decide(
                false,false,false,false,
                BackPolicy.Screen.BROWSER,true,false,true)
                == BackPolicy.Decision.WEB_BACK);
        check("tanpa riwayat keluar ke HUB", BackPolicy.decide(
                false,false,false,false,
                BackPolicy.Screen.BROWSER,true,false,false)
                == BackPolicy.Decision.TO_HUB);
        System.out.println("BACK_POLICY_TESTS_OK " + passed + "/" + passed);
    }
}

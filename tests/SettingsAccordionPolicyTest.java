package id.jek.museng;

import java.util.HashSet;
import java.util.Set;

/** Accordion setelan lazy v4.4.0: toggle tanpa mengubah nilai. */
public class SettingsAccordionPolicyTest {
    static int passed, failed;
    static void check(String name, boolean cond) {
        if (cond) passed++;
        else { failed++; System.out.println("FAIL " + name); }
    }
    public static void main(String[] args) {
        Set<String> s = new HashSet<>();
        check("awal semua tertutup",
                !SettingsAccordionPolicy.isExpanded(s, "otomasi"));
        s = SettingsAccordionPolicy.toggle(s, "otomasi");
        check("ketuk membuka", SettingsAccordionPolicy.isExpanded(s, "otomasi"));
        s = SettingsAccordionPolicy.toggle(s, "sesi");
        check("dua kategori bisa terbuka",
                SettingsAccordionPolicy.isExpanded(s, "otomasi")
                        && SettingsAccordionPolicy.isExpanded(s, "sesi"));
        s = SettingsAccordionPolicy.toggle(s, "otomasi");
        check("ketuk lagi menutup, lain tetap",
                !SettingsAccordionPolicy.isExpanded(s, "otomasi")
                        && SettingsAccordionPolicy.isExpanded(s, "sesi"));
        check("toggle tidak mengubah set asal",
                SettingsAccordionPolicy.toggle(s, "tema") != s
                        && !s.contains("tema"));
        check("null aman",
                SettingsAccordionPolicy.toggle(null, "x").contains("x")
                        && !SettingsAccordionPolicy.isExpanded(null, "x"));
        check("lazy: bangun hanya terbuka pertama kali",
                SettingsAccordionPolicy.shouldBuild(true, false)
                        && !SettingsAccordionPolicy.shouldBuild(true, true)
                        && !SettingsAccordionPolicy.shouldBuild(false, false));
        System.out.println("SettingsAccordionPolicyTest " + passed + "/"
                + (passed + failed));
        if (failed > 0) System.exit(1);
    }
}

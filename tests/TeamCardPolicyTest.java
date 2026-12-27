package id.jek.museng;

import java.util.HashSet;
import java.util.Set;

public class TeamCardPolicyTest {
    static int passed;
    static void check(String n, boolean c) {
        if (!c) throw new AssertionError("FAIL: " + n);
        passed++; System.out.println("ok - " + n);
    }
    public static void main(String[] args) {
        Set<String> s = new HashSet<>();
        check("kosong menyusut bawaan",
                !TeamCardPolicy.isExpanded(s, "r1", "poll", true));
        check("toggle buka kosong",
                TeamCardPolicy.toggle(s, "r1", "poll", true)
                        && TeamCardPolicy.isExpanded(
                                s, "r1", "poll", true));
        check("ruangan lain tetap menyusut",
                !TeamCardPolicy.isExpanded(s, "r2", "poll", true));
        check("toggle tutup lagi",
                !TeamCardPolicy.toggle(s, "r1", "poll", true)
                        && !TeamCardPolicy.isExpanded(
                                s, "r1", "poll", true));
        check("berisi terbuka bawaan",
                TeamCardPolicy.isExpanded(s, "r1", "stock", false));
        check("berisi bisa ditutup",
                !TeamCardPolicy.toggle(s, "r1", "stock", false)
                        && !TeamCardPolicy.isExpanded(
                                s, "r1", "stock", false));
        check("berisi dibuka lagi",
                TeamCardPolicy.toggle(s, "r1", "stock", false));
        System.out.println("TeamCardPolicyTest " + passed + "/"
                + passed + " passed");
    }
}

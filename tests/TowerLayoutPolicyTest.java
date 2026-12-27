package id.jek.museng;

public class TowerLayoutPolicyTest {
    static int passed;
    static void check(String n, boolean c) {
        if (!c) throw new AssertionError("FAIL: " + n);
        passed++; System.out.println("ok - " + n);
    }
    public static void main(String[] args) {
        check("0 ringkas CTA",
                TowerLayoutPolicy.layout(0).tier
                        == TowerLayoutPolicy.Tier.EMPTY
                        && TowerLayoutPolicy.heightDp(0) == 64);
        check("1 lantai besar",
                TowerLayoutPolicy.layout(1).cols == 1
                        && TowerLayoutPolicy.layout(1).rows == 1);
        check("2 lantai, bukan 4 kolom",
                TowerLayoutPolicy.layout(2).cols == 1
                        && TowerLayoutPolicy.layout(2).rows == 2
                        && TowerLayoutPolicy.layout(2).tier
                                == TowerLayoutPolicy.Tier.FLOORS);
        check("4 grid 2x2",
                TowerLayoutPolicy.layout(4).cols == 2
                        && TowerLayoutPolicy.layout(4).rows == 2);
        check("8 empat kolom",
                TowerLayoutPolicy.layout(8).cols == 4
                        && TowerLayoutPolicy.layout(8).rows == 2);
        check("24 enam-delapan kolom",
                TowerLayoutPolicy.layout(24).cols == 8
                        && TowerLayoutPolicy.layout(24).rows == 3
                        && TowerLayoutPolicy.layout(24).overflow == 0);
        check("25 tile+overflow",
                TowerLayoutPolicy.layout(25).visible == 24
                        && TowerLayoutPolicy.layout(25).overflow == 1);
        check("100 overflow jujur",
                TowerLayoutPolicy.layout(100).overflow == 76);
        boolean colsOk = true;
        for (int n = 1; n <= 100; n++) {
            if (TowerLayoutPolicy.layout(n).cols > Math.max(1, n)
                    && n <= 24) colsOk = false;
        }
        check("kolom tidak melebihi akun", colsOk);
        System.out.println("TowerLayoutPolicyTest " + passed + "/"
                + passed + " passed");
    }
}

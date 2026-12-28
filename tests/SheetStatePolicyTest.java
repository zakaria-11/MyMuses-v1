package id.jek.museng;
public class SheetStatePolicyTest {
    static int passed;
    static void check(String n, boolean c) {
        if (!c) throw new AssertionError("FAIL: " + n);
        passed++; System.out.println("ok - " + n);
    }
    public static void main(String[] args) {
        // Status berulang 20x: sheet terbuka tetap, nol show lagi.
        boolean open = true, visible = true; int shows = 0;
        for (int i = 0; i < 20; i++) {
            if (SheetStatePolicy.shouldShow(open, visible)) shows++;
        }
        check("sheet diam status berulang nol show", shows == 0);
        check("hide idempoten tertutup", !SheetStatePolicy.shouldHide(false,false));
        check("status sama nol setText", !SheetStatePolicy.statusChanged("Sudah login","Sudah login"));
        check("status beda setText", SheetStatePolicy.statusChanged("Sudah login","Bekerja"));
        check("transien auto-review ditahan", SheetStatePolicy.transientHeld(4000,3999)
                && !SheetStatePolicy.transientHeld(4000,4000));
        check("toast guard dedupe 60dtk", !SheetStatePolicy.guardToastAllowed("a|unggah",1000,"a|unggah",2000)
                && SheetStatePolicy.guardToastAllowed("a|unggah",1000,"a|unggah",61000)
                && SheetStatePolicy.guardToastAllowed("a|unggah",1000,"b|unggah",2000));
        check("timeout tab hangat bukan gagal", !SheetStatePolicy.skeletonTimeoutIsError(true,0)
                && !SheetStatePolicy.skeletonTimeoutIsError(false,40)
                && SheetStatePolicy.skeletonTimeoutIsError(false,0));
        System.out.println("SHEET_STATE_TESTS_OK "+passed+"/"+passed);
    }
}

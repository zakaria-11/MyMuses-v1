package id.jek.museng;
public class DeckPolicyTest {
    static int passed;
    static void check(String n, boolean c) {
        if (!c) throw new AssertionError("FAIL: " + n);
        passed++; System.out.println("ok - " + n);
    }
    public static void main(String[] args) {
        check("peek 18", DeckPolicy.PEEK_DP == 18
                && DeckPolicy.hiddenTranslationPx(80,18) == 62);
        check("wiggle cap", DeckPolicy.wiggleActive(
                true,false,true,false,false,2499)
                && !DeckPolicy.wiggleActive(
                true,false,true,false,false,2500));
        check("wiggle berhenti slop/detach/pause/reduce",
                !DeckPolicy.wiggleActive(true,true,true,false,false,0)
                && !DeckPolicy.wiggleActive(true,false,false,false,false,0)
                && !DeckPolicy.wiggleActive(true,false,true,true,false,0)
                && !DeckPolicy.wiggleActive(true,false,true,false,true,0));
        check("rotasi batas", Math.abs(DeckPolicy.rotationAt(55)) <= 1.4f
                && Math.abs(DeckPolicy.translationAt(0)) <= 1.2f);
        check("highlight transparan micro-scale",
                DeckPolicy.HIGHLIGHT == 0
                && DeckPolicy.MICRO_SCALE > 1f);
        System.out.println("DECK_TESTS_OK "+passed+"/"+passed);
    }
}

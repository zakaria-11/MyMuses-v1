package id.jek.museng;

public class WebBubblePolicyTest {
    static int passed;
    static void check(String n, boolean c) {
        if (!c) throw new AssertionError("FAIL: " + n);
        passed++; System.out.println("ok - " + n);
    }
    public static void main(String[] args) {
        check("target>=48", WebBubblePolicy.TARGET_DP >= 48);
        check("idle pudar 0.25", WebBubblePolicy.alpha(
                false,false,true,false,false) == 0.25f);
        check("sentuh jelas", WebBubblePolicy.alpha(
                true,false,true,false,false) == 1f);
        check("badge terbaca", WebBubblePolicy.alpha(
                false,false,true,true,false) >= 0.9f);
        check("keyboard peek", WebBubblePolicy.alpha(
                false,false,true,false,true) == 0.45f);
        check("clamp composer", WebBubblePolicy.clampY(
                9999, 800, 52, 8, 96) == 800-52-8-96);
        check("clamp kiri atas", WebBubblePolicy.clampX(
                -50, 360, 52, 8) == 8
                && WebBubblePolicy.clampY(-50,800,52,8,96)==8);
        check("snap tepi", WebBubblePolicy.snapX(20,360,52,8)==8
                && WebBubblePolicy.snapX(300,360,52,8)==300);
        check("peek separuh", WebBubblePolicy.peekTranslationX(
                true,52)==-26
                && WebBubblePolicy.peekTranslationX(false,52)==26);
        check("idle 2dtk render langsung pudar",
                WebBubblePolicy.IDLE_FADE_MS == 2000
                && WebBubblePolicy.renderAlpha(1000, 3000,
                        false,false,false) == 0.25f
                && WebBubblePolicy.renderAlpha(1000, 2999,
                        false,false,false) == 1f);
        check("badge hanya aktif nyata",
                WebBubblePolicy.badgeVisible(true,true)
                && !WebBubblePolicy.badgeVisible(true,false)
                && !WebBubblePolicy.badgeVisible(false,true));
        System.out.println("WEB_BUBBLE_TESTS_OK "+passed+"/"+passed);
    }
}

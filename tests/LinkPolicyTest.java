package id.jek.museng;

/** Start-URL validation: sleeping accounts reopen on their last chat. */
public final class LinkPolicyTest {
    private static int passed;
    private static int failed;

    private static void check(String name, boolean cond) {
        if (cond) passed++;
        else { failed++; System.out.println("FAIL: " + name); }
    }

    public static void main(String[] args) {
        String home = "https://muse.ai/";
        check("chat muse.ai dipertahankan",
                LinkPolicy.startUrl("https://muse.ai/chat/abc", home)
                        .equals("https://muse.ai/chat/abc"));
        check("www dipertahankan",
                LinkPolicy.startUrl("https://www.muse.ai/chat/x?y=1", home)
                        .equals("https://www.muse.ai/chat/x?y=1"));
        check("root dipertahankan",
                LinkPolicy.startUrl("https://muse.ai", home)
                        .equals("https://muse.ai"));
        check("null -> home", LinkPolicy.startUrl(null, home).equals(home));
        check("kosong -> home", LinkPolicy.startUrl("", home).equals(home));
        check("http -> home",
                LinkPolicy.startUrl("http://muse.ai/chat/x", home)
                        .equals(home));
        check("lookalike -> home",
                LinkPolicy.startUrl("https://muse.ai.evil.com/chat", home)
                        .equals(home));
        check("userinfo -> home",
                LinkPolicy.startUrl("https://muse.ai@evil.com/", home)
                        .equals(home));
        check("subdomain lain -> home",
                LinkPolicy.startUrl("https://api.muse.ai/chat", home)
                        .equals(home));
        check("javascript -> home",
                LinkPolicy.startUrl("javascript:alert(1)", home).equals(home));
        System.out.println("LinkPolicyTest: " + passed + " passed, "
                + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}

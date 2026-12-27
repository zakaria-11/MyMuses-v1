package id.jek.museng;

public class AuthStatePolicyTest {
    static int passed;
    static void check(String n, boolean c) {
        if (!c) throw new AssertionError("FAIL: " + n);
        passed++; System.out.println("ok - " + n);
    }
    public static void main(String[] args) {
        AuthStatePolicy.Result r = AuthStatePolicy.next(
                "authenticated", "unknown", 0);
        check("unknown tak menurunkan authenticated",
                "authenticated".equals(r.state) && !r.persist);
        r = AuthStatePolicy.next("logged_out", "unknown", 0);
        check("unknown tak mengubah logged_out",
                "logged_out".equals(r.state) && !r.persist);
        r = AuthStatePolicy.next("authenticated", "logged_out", 0);
        check("logged_out pertama belum stabil",
                "authenticated".equals(r.state) && !r.persist
                        && r.loggedOutStreak == 1);
        r = AuthStatePolicy.next(r.state, "logged_out",
                r.loggedOutStreak);
        check("logged_out kedua stabil+persist",
                "logged_out".equals(r.state) && r.persist);
        r = AuthStatePolicy.next("authenticated", "logged_out", 1);
        r = AuthStatePolicy.next(r.state, "authenticated",
                r.loggedOutStreak);
        check("authenticated mereset streak",
                "authenticated".equals(r.state)
                        && r.loggedOutStreak == 0);
        r = AuthStatePolicy.next("unknown", "logged_out", 0);
        check("dari unknown logged_out langsung",
                "logged_out".equals(r.state) && r.persist);
        r = AuthStatePolicy.next("logged_out", "authenticated", 0);
        check("login lagi persist",
                "authenticated".equals(r.state) && r.persist);
        r = AuthStatePolicy.next("authenticated", "aneh", 0);
        check("nilai asing diabaikan",
                "authenticated".equals(r.state) && !r.persist);
        System.out.println("AuthStatePolicyTest " + passed + "/"
                + passed + " passed");
    }
}

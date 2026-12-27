package id.jek.museng;

/** Transisi status login murni (v1.1.2): sinyal unknown tidak
 *  menurunkan status dikenal dan tidak pernah dipersist;
 *  logged_out dari authenticated butuh 2 scan stabil berurutan. */
final class AuthStatePolicy {
    static final class Result {
        final String state;
        final boolean persist;
        final int loggedOutStreak;
        Result(String state, boolean persist, int streak) {
            this.state = state;
            this.persist = persist;
            this.loggedOutStreak = streak;
        }
    }

    private AuthStatePolicy() { }

    static boolean known(String state) {
        return "authenticated".equals(state)
                || "logged_out".equals(state);
    }

    static Result next(String current, String observed,
                       int loggedOutStreak) {
        String cur = current == null ? "unknown" : current;
        if (!known(observed)) {
            // unknown / nilai asing: pertahankan, jangan persist.
            return new Result(cur, false, 0);
        }
        if ("authenticated".equals(observed)) {
            return new Result("authenticated",
                    !"authenticated".equals(cur), 0);
        }
        // observed logged_out
        if ("authenticated".equals(cur)) {
            int streak = loggedOutStreak + 1;
            if (streak < 2) return new Result(cur, false, streak);
            return new Result("logged_out", true, 0);
        }
        return new Result("logged_out",
                !"logged_out".equals(cur), 0);
    }
}

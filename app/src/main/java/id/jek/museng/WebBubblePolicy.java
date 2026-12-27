package id.jek.museng;

/** Policy murni gelembung Web full-bleed (v1.1.3). */
final class WebBubblePolicy {
    static final int SIZE_DP = 52;
    static final int TARGET_DP = 52;
    static final int COMPOSER_RESERVE_DP = 96;
    static final int EDGE_MARGIN_DP = 8;
    static final long IDLE_FADE_MS = 3500L;
    static final float IDLE_ALPHA = 0.25f;
    static final float BADGE_ALPHA = 0.92f;
    static final float KEYBOARD_PEEK_ALPHA = 0.45f;

    static float alpha(boolean touched, boolean menuOpen,
                       boolean idle, boolean badge,
                       boolean keyboardOpen) {
        if (touched || menuOpen) return 1f;
        if (badge) return BADGE_ALPHA;
        if (keyboardOpen) return KEYBOARD_PEEK_ALPHA;
        return idle ? IDLE_ALPHA : 1f;
    }

    static int clampX(int x, int width, int size, int margin) {
        return Math.max(margin, Math.min(x,
                Math.max(margin, width - size - margin)));
    }

    static int clampY(int y, int height, int size, int margin,
                      int composerReserve) {
        int max = Math.max(margin,
                height - size - margin - composerReserve);
        return Math.max(margin, Math.min(y, max));
    }

    static int snapX(int x, int width, int size, int margin) {
        return x + size / 2 < width / 2 ? margin
                : Math.max(margin, width - size - margin);
    }

    static int peekTranslationX(boolean leftEdge, int size) {
        return leftEdge ? -size / 2 : size / 2;
    }

    private WebBubblePolicy() { }
}

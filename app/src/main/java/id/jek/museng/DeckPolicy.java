package id.jek.museng;
/** Policy murni dek kaca bawah + wiggle sentuh (v1.1.4). */
final class DeckPolicy {
    static final int PEEK_DP = 18;
    static final long HIDE_DELAY_MS = 2500L;
    static final long WIGGLE_CYCLE_MS = 220L;
    static final long WIGGLE_CAP_MS = 2500L;
    static final long HAPTIC_TICK_MS = 200L;
    static final float WIGGLE_ROTATION = 1.4f;
    static final float WIGGLE_TRANSLATION_DP = 1.2f;
    static final float MICRO_SCALE = 1.06f;
    static final int GLASS_ALPHA = 0xD9;
    static final int HIGHLIGHT = 0x00000000;
    static int hiddenTranslationPx(int deckHeightPx, int peekPx) {
        return Math.max(0, deckHeightPx - Math.max(0, peekPx));
    }
    static boolean wiggleActive(boolean pressed, boolean movedBeyondSlop,
            boolean attached, boolean paused, boolean reduce,
            long elapsedMs) {
        return pressed && !movedBeyondSlop && attached && !paused
                && !reduce && elapsedMs < WIGGLE_CAP_MS;
    }
    static float rotationAt(long elapsedMs) {
        double phase = (elapsedMs % WIGGLE_CYCLE_MS)
                / (double) WIGGLE_CYCLE_MS;
        return (float) (Math.sin(phase * Math.PI * 2)
                * WIGGLE_ROTATION);
    }
    static float translationAt(long elapsedMs) {
        double phase = (elapsedMs % WIGGLE_CYCLE_MS)
                / (double) WIGGLE_CYCLE_MS;
        return (float) (Math.cos(phase * Math.PI * 2)
                * WIGGLE_TRANSLATION_DP);
    }
    private DeckPolicy() { }
}

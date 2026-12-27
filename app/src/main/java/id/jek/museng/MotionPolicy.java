package id.jek.museng;

/** Gerak tenang Menara Lampu (v1.1.0), logika murni.
 *  Hanya alpha/translasi/skala; tidak pernah padding/insets/layout. */
final class MotionPolicy {
    static final float ENTER_ALPHA_MIN = 0.92f;
    static final int ENTER_TRANSLATION_DP = 12;
    static final int FAST_MS = 120;
    static final int BASE_MS = 200;
    static final int ENTRANCE_MS = 280;
    static final int COUNT_MS = 350;
    static final int LIFT_MS = 360;
    static final int PULSE_MS = 1600;
    static final float PULSE_MIN_ALPHA = 0.75f;
    static final int STAGGER_MS = 35;
    static final int STAGGER_MAX = 8;

    static int staggerDelayMs(int position, boolean reduce) {
        if (reduce || position <= 0) return 0;
        return Math.min(position, STAGGER_MAX) * STAGGER_MS;
    }

    static boolean entranceAllowed(boolean reduce, boolean foreground,
                                   boolean keyboardOpen) {
        return !reduce && foreground && !keyboardOpen;
    }

    /** Entrance hanya ganti layar sungguhan; render data nol
     *  entrance ulang (83 titik render bangun ulang). */
    static boolean shouldEnter(String previousScreen, String nextScreen,
                               boolean reduce, float durationScale) {
        if (reduce || durationScale <= 0f) return false;
        if (nextScreen == null || "BROWSER".equals(nextScreen)) {
            return false;
        }
        return previousScreen == null
                || !previousScreen.equals(nextScreen);
    }

    static boolean animEnabled(boolean reduce, float durationScale) {
        return !reduce && durationScale > 0f;
    }

    /** Arah transisi tab menurut urutan nav; BROWSER dikecualikan. */
    static int tabDirection(int fromIndex, int toIndex) {
        if (fromIndex < 0 || toIndex < 0 || fromIndex == toIndex) {
            return 0;
        }
        return toIndex > fromIndex ? 1 : -1;
    }

    static final int PULSE_REGISTRY_MAX = 10;

    /** Denyut hanya Bekerja/Memanaskan, maks cap sesi, berhenti
     *  saat latar/keyboard/reduceAnimations. */
    static boolean pulseAllowed(HubPolicy.Status status, int pulseIndex,
                                int sessionCap, boolean reduce,
                                boolean foreground, boolean keyboardOpen) {
        if (reduce || !foreground || keyboardOpen) return false;
        if (status != HubPolicy.Status.WORKING
                && status != HubPolicy.Status.WARMING) return false;
        int cap = Math.max(1, sessionCap);
        return pulseIndex >= 0 && pulseIndex < cap;
    }

    static float pulseAlpha(float fraction) {
        float f = Math.max(0f, Math.min(1f, fraction));
        return PULSE_MIN_ALPHA + (1f - PULSE_MIN_ALPHA) * f;
    }

    private MotionPolicy() { }
}

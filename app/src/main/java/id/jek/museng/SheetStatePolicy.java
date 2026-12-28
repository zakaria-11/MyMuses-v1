package id.jek.museng;
/** Idempotensi sheet/status/toast v1.2.4: status bridge berulang
 *  tidak boleh show/hide/rebuild sheet atau menimpa teks. */
final class SheetStatePolicy {
    static final long GUARD_TOAST_DEDUPE_MS = 60_000L;
    static final long STATUS_TRANSIENT_MS = 3_000L;
    private SheetStatePolicy() { }
    static boolean shouldShow(boolean open, boolean visible) {
        return !(open && visible);
    }
    static boolean shouldHide(boolean open, boolean visible) {
        return open || visible;
    }
    static boolean statusChanged(String oldText, String newText) {
        return newText != null && !newText.equals(oldText);
    }
    static boolean transientHeld(long untilMs, long nowMs) {
        return nowMs < untilMs;
    }
    static boolean guardToastAllowed(String lastKey, long lastAt,
                                     String key, long nowMs) {
        return key == null || !key.equals(lastKey)
                || nowMs - lastAt >= GUARD_TOAST_DEDUPE_MS;
    }
    /** Timeout skeleton hanya gagal bila belum ada URL commit dan
     *  progress belum bergerak; tab hangat yang sudah termuat
     *  tidak gagal palsu. */
    static boolean skeletonTimeoutIsError(boolean hasCommittedUrl,
                                          int progress) {
        return !hasCommittedUrl && progress <= 0;
    }
}

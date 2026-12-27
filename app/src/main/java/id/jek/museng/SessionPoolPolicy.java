package id.jek.museng;

import java.util.ArrayList;
import java.util.List;
import java.util.Collection;
import java.util.Set;

/**
 * Pure admission/eviction logic for the warm WebView session pool
 * (HUB skala besar, v4.1.0). No Android dependencies so it can be
 * unit-tested on the JVM (tests/SessionPoolPolicyTest.java).
 *
 * Rules:
 * - The number of accounts is unlimited; only live WebView sessions
 *   are capped (preset Hemat 2 / Seimbang 3 / Kencang 5 / Maks 8).
 * - Eviction is LRU-first and only ever drops idle tabs. Protected
 *   tabs (active, working, discussion/broadcast/pending-fill) are
 *   never evicted to make room for a new account.
 * - If every slot is held by a protected tab, a new account is NOT
 *   admitted (canAdmit=false): the caller queues it with a clear
 *   message instead of crashing or killing live work.
 */
final class SessionPoolPolicy {

    static final int[] PRESETS = {2, 3, 5, 8};
    static final String[] PRESET_NAMES = {"Hemat", "Seimbang", "Kencang", "Maks"};
    static final int MIN = 1;
    static final int MAX = 8;
    static final int DEFAULT = 3;

    private SessionPoolPolicy() { }

    /** Old values (1..5 from the stepper era) stay valid as-is. */
    static int clamp(int value) {
        return Math.max(MIN, Math.min(MAX, value));
    }

    /** Index into PRESETS, or -1 for a legacy custom value (1 or 4). */
    static int presetIndex(int value) {
        for (int i = 0; i < PRESETS.length; i++) {
            if (PRESETS[i] == value) return i;
        }
        return -1;
    }

    static String presetLabel(int value) {
        int i = presetIndex(value);
        return i >= 0 ? PRESET_NAMES[i] + " " + value : "Kustom " + value;
    }

    /** RAM warning threshold: Kencang/Maks on a low-RAM phone. */
    static boolean needsRamWarning(int value) {
        return value >= 5;
    }

    /**
     * May a tab for targetId be created now?
     *
     * @param lruOrder     pool account ids, least-recently-used first
     * @param protectedIds ids that must never be evicted (working etc.)
     * @param max          session cap
     * @param targetId     account that wants a tab
     */
    static boolean canAdmit(List<String> lruOrder, Set<String> protectedIds,
                            int max, String targetId) {
        if (lruOrder.contains(targetId)) return true;
        if (lruOrder.size() < max) return true;
        for (String id : lruOrder) {
            if (!protectedIds.contains(id)) return true; // idle victim exists
        }
        return false; // every slot is protected -> queue, never crash
    }

    /**
     * LRU-first list of idle tabs to drop so the pool fits max.
     * Protected tabs are skipped, so the result may leave the pool
     * above max when live work occupies the slots (by design).
     */
    static List<String> evictionVictims(List<String> lruOrder,
                                        Set<String> protectedIds, int max) {
        return evictionVictims(lruOrder, protectedIds, null, max);
    }

    /**
     * Prioritas korban (v4.4.0): tab idle TANPA otomasi dibuang
     * lebih dulu (LRU), tab idle ber-otomasi paling akhir supaya
     * auto-approve/auto-choice tidak kehilangan tabnya duluan.
     * Tab ber-otomasi BUKAN protected mutlak: bila semua korban
     * ber-otomasi, mereka tetap bisa dibuang agar pool muat cap.
     * Protected (aktif/bekerja/diskusi/dll) tidak pernah dibuang.
     */
    static List<String> evictionVictims(List<String> lruOrder,
                                        Set<String> protectedIds,
                                        Set<String> automationIds,
                                        int max) {
        List<String> victims = new ArrayList<>();
        int size = lruOrder.size();
        for (int pass = 0; pass < 2 && size > max; pass++) {
            for (String id : lruOrder) {
                if (size <= max) break;
                if (protectedIds.contains(id)) continue;
                if (victims.contains(id)) continue;
                boolean automation = automationIds != null
                        && automationIds.contains(id);
                if (pass == 0 && automation) continue;
                victims.add(id);
                size--;
            }
        }
        return victims;
    }

    /** Free slots for warming up: never negative. */
    static int freeSlots(int poolSize, int max) {
        return Math.max(0, max - poolSize);
    }

    /**
     * Single tab-protection rule shared by pool eviction AND
     * onTrimMemory (audit v4.3.0: trim used a narrower rule and
     * could destroy approve-all/broadcast/warm-up tabs mid-flight).
     * Protected: active, working, discussion participants/current,
     * broadcast remaining, approve-all current+remaining, warm-up
     * current+queue, pending-fill target.
     */
    static boolean isProtected(String id, String activeId,
                               Collection<String> workingIds,
                               Collection<String> discussionIds,
                               Collection<String> broadcastRemaining,
                               Collection<String> approveRemaining,
                               Collection<String> warmRemaining,
                               String pendingFillId) {
        if (id == null) return false;
        if (id.equals(activeId) || id.equals(pendingFillId)) return true;
        return contains(workingIds, id) || contains(discussionIds, id)
                || contains(broadcastRemaining, id)
                || contains(approveRemaining, id)
                || contains(warmRemaining, id);
    }

    private static boolean contains(Collection<String> ids, String id) {
        return ids != null && ids.contains(id);
    }
}

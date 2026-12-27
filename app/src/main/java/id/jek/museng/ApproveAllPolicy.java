package id.jek.museng;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * Pure queue logic for the one-tap "Setujui semua izin" sweep
 * (v4.2.0). No Android dependencies so it can be unit-tested on
 * the JVM (tests/ApproveAllPolicyTest.java).
 *
 * The sweep visits accounts one at a time: known-pending first,
 * then warm tabs, then sleeping accounts (most recently active
 * first). Only the chat loaded in an account's tab can ever be
 * approved; accounts that cannot be loaded are reported honestly
 * as NOT_LOADED instead of being claimed as done. Sensitive
 * cards are skipped and recorded, never approved.
 */
final class ApproveAllPolicy {

    enum Outcome {
        APPROVED,      // at least one card approved, none left pending
        NONE,          // loaded, no approval card waiting
        SENSITIVE,     // sensitive card skipped for manual review
        NOT_LOADED,    // session could not be loaded (fallback/no slot)
        TIMEOUT,       // page/bridge never became ready in time
        NEEDS_LOGIN,   // session expired, cannot approve
        GATE_SKIPPED,  // gerbang pra-kirim gagal, dilewati + alasan
        UNCONFIRMED,   // klik terkirim/kartu terlihat, hilang belum terkonfirmasi
        STOPPED        // user pressed Stop before this account
    }

    /** One candidate account with the facts ordering needs. */
    static final class Candidate {
        final String id;
        final boolean knownPending;
        final boolean warm;
        final long lastActiveAt;

        Candidate(String id, boolean knownPending, boolean warm,
                  long lastActiveAt) {
            this.id = id;
            this.knownPending = knownPending;
            this.warm = warm;
            this.lastActiveAt = lastActiveAt;
        }
    }

    /**
     * Visit order: known-pending first (the ones Aja is waiting
     * on), then warm tabs, then sleeping accounts by recency.
     * Duplicate ids collapse to their first (best) position.
     */
    static List<String> order(List<Candidate> candidates) {
        List<Candidate> sorted = new ArrayList<>(candidates);
        sorted.sort((x, y) -> {
            if (x.knownPending != y.knownPending) {
                return x.knownPending ? -1 : 1;
            }
            if (x.warm != y.warm) return x.warm ? -1 : 1;
            return Long.compare(y.lastActiveAt, x.lastActiveAt);
        });
        LinkedHashSet<String> ids = new LinkedHashSet<>();
        for (Candidate c : sorted) {
            if (c.id != null && !c.id.isEmpty()) ids.add(c.id);
        }
        return new ArrayList<>(ids);
    }

    /**
     * Mutable sweep state. start() refuses to run twice
     * (non-reentrant: a double tap never starts two queues),
     * stop() is idempotent, and every account records exactly
     * one outcome.
     */
    static final class Sweep {
        private final List<String> queue;
        private int index;
        private boolean running;
        private boolean stopRequested;
        private final List<String> log = new ArrayList<>();
        private int approved, none, sensitive, notLoaded, timeout,
                needsLogin, stopped, gateSkipped, unconfirmed;

        Sweep(List<String> orderedIds) {
            this.queue = new ArrayList<>(orderedIds);
        }

        /** false when a sweep is already running or queue empty. */
        boolean start() {
            if (running || queue.isEmpty()) return false;
            running = true;
            stopRequested = false;
            index = 0;
            return true;
        }

        boolean isRunning() { return running; }
        boolean isStopRequested() { return stopRequested; }
        int total() { return queue.size(); }
        /** 1-based position of the account being processed. */
        int position() { return Math.min(index + 1, queue.size()); }
        int doneCount() { return index; }

        String current() {
            return running && index < queue.size() ? queue.get(index) : null;
        }

        /** Ids not yet processed (current first); protected from eviction. */
        List<String> remainingIds() {
            if (!running) return new ArrayList<>();
            return new ArrayList<>(queue.subList(
                    Math.min(index, queue.size()), queue.size()));
        }

        void requestStop() {
            if (running) stopRequested = true;
        }

        /**
         * Record the current account's outcome and advance.
         * Returns the next account id, or null when the sweep is
         * finished (including after Stop: remaining accounts are
         * counted STOPPED so the summary stays honest).
         */
        String recordAndNext(String accountName, Outcome outcome) {
            if (!running || index >= queue.size()) return null;
            tally(outcome);
            log.add(accountName + ": " + label(outcome));
            index++;
            if (stopRequested) {
                while (index < queue.size()) {
                    tally(Outcome.STOPPED);
                    index++;
                }
            }
            if (index >= queue.size()) {
                running = false;
                return null;
            }
            return queue.get(index);
        }

        private void tally(Outcome o) {
            switch (o) {
                case APPROVED: approved++; break;
                case NONE: none++; break;
                case SENSITIVE: sensitive++; break;
                case NOT_LOADED: notLoaded++; break;
                case TIMEOUT: timeout++; break;
                case NEEDS_LOGIN: needsLogin++; break;
                case GATE_SKIPPED: gateSkipped++; break;
                case UNCONFIRMED: unconfirmed++; break;
                case STOPPED: stopped++; break;
            }
        }

        static String label(Outcome o) {
            switch (o) {
                case APPROVED: return "disetujui";
                case NONE: return "tidak ada izin menunggu";
                case SENSITIVE: return "sensitif, dilewati untuk tinjau manual";
                case NOT_LOADED: return "sesi belum termuat";
                case TIMEOUT: return "timeout memuat halaman";
                case NEEDS_LOGIN: return "perlu login ulang";
                case GATE_SKIPPED: return "dilewati gerbang pra-kirim";
                case UNCONFIRMED: return "belum terkonfirmasi hilang";
                case STOPPED: return "dihentikan";
                default: return o.name();
            }
        }

        List<String> log() { return new ArrayList<>(log); }

        /** Honest one-line summary; zero buckets are omitted. */
        String summary() {
            List<String> parts = new ArrayList<>();
            if (approved > 0) parts.add(approved + " disetujui");
            if (sensitive > 0) parts.add(sensitive + " sensitif dilewati");
            if (none > 0) parts.add(none + " tanpa izin menunggu");
            if (notLoaded > 0) parts.add(notLoaded + " belum termuat");
            if (timeout > 0) parts.add(timeout + " timeout");
            if (needsLogin > 0) parts.add(needsLogin + " perlu login");
            if (gateSkipped > 0) parts.add(gateSkipped + " dilewati gerbang pra-kirim");
            if (unconfirmed > 0) parts.add(unconfirmed + " belum terkonfirmasi");
            if (stopped > 0) parts.add(stopped + " dihentikan");
            if (parts.isEmpty()) return "Tidak ada akun yang diproses.";
            return String.join(", ", parts) + ".";
        }
    }

    /**
     * Honest per-account outcome decision (audit v4.3.0). A Tinjau
     * (review) click alone is never APPROVED: approval requires a
     * final-button click AND a later probe showing the card gone.
     * Returns null to keep polling.
     */
    static Outcome decide(boolean sawPending, int finalClicks,
                          int reviewClicks, boolean pendingNow,
                          boolean deadlineReached) {
        if (deadlineReached) {
            if (sawPending || finalClicks > 0 || reviewClicks > 0) {
                return Outcome.UNCONFIRMED;
            }
            return Outcome.TIMEOUT;
        }
        if (pendingNow) return null;
        if (finalClicks > 0) return Outcome.APPROVED;
        if (sawPending && reviewClicks > 0) return Outcome.UNCONFIRMED;
        if (sawPending) return null; // card may reappear; wait/deadline
        return Outcome.NONE;
    }

    /** Deadline extension with a hard cap: never past hardDeadline. */
    static long capDeadline(long now, long current, long hardDeadline) {
        return Math.min(hardDeadline, Math.max(current, now + 8_000));
    }

    private ApproveAllPolicy() { }
}

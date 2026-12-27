package id.jek.museng;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Pure dedupe/expiry/migration logic for Approval Izin entries.
 *
 * A pending sensitive card is re-reported by the bridge on every scan;
 * without dedupe the list fills with identical "Tinjau manual: ..."
 * rows (reported by the user with a screenshot). Same account + status
 * + title collapses into one entry whose timestamp refreshes and whose
 * repeat count grows. Pending entries expire after one hour without a
 * refresh (the card is gone), decided log entries after seven days.
 * Migration runs the same cleanup over entries stored by older
 * versions. No account/session/settings data is touched.
 */
public final class ApprovalPolicy {

    public static final long PENDING_TTL_MS = 60L * 60L * 1000L;
    public static final long DECIDED_TTL_MS = 7L * 24L * 60L * 60L * 1000L;

    public static final class Entry {
        public String id = "";
        public String title = "";
        public String detail = "";
        public String accountId = "";
        public String status = "menunggu";
        public long ts;
        public int repeats = 1;

        public Entry() { }

        public Entry(String id, String title, String detail,
                     String accountId, String status, long ts) {
            this.id = id == null ? "" : id;
            this.title = title == null ? "" : title;
            this.detail = detail == null ? "" : detail;
            this.accountId = accountId == null ? "" : accountId;
            this.status = status == null ? "menunggu" : status;
            this.ts = ts;
        }
    }

    private ApprovalPolicy() { }

    static String normalizeTitle(String title) {
        if (title == null) return "";
        return title.trim().toLowerCase(Locale.ROOT)
                .replaceAll("\\s+", " ");
    }

    /** Dedupe key: account + kind (status) + title. */
    public static String key(Entry e) {
        return (e.accountId == null ? "" : e.accountId)
                + "|" + (e.status == null ? "" : e.status)
                + "|" + normalizeTitle(e.title);
    }

    /**
     * Adds {@code entry} at the front, or refreshes the existing entry
     * with the same key (timestamp, detail, repeat count) and moves it
     * to the front instead of stacking a duplicate row.
     * Returns true when a new row was created.
     */
    public static boolean addOrUpdate(List<Entry> list, Entry entry) {
        String k = key(entry);
        for (int i = 0; i < list.size(); i++) {
            Entry old = list.get(i);
            if (key(old).equals(k)) {
                old.ts = Math.max(old.ts, entry.ts);
                if (entry.detail != null && !entry.detail.isEmpty()) {
                    old.detail = entry.detail;
                }
                old.repeats = Math.max(1, old.repeats) + 1;
                list.remove(i);
                list.add(0, old);
                return false;
            }
        }
        entry.repeats = Math.max(1, entry.repeats);
        list.add(0, entry);
        return true;
    }

    /**
     * Collapses duplicates already in the list (migration of entries
     * stored by older versions). The first occurrence (newest, list is
     * newest-first) wins; repeat counts and the newest timestamp are
     * merged. Returns how many rows were removed.
     */
    public static int dedupe(List<Entry> list) {
        Map<String, Entry> seen = new LinkedHashMap<>();
        List<Entry> out = new ArrayList<>();
        int removed = 0;
        for (Entry e : list) {
            String k = key(e);
            Entry kept = seen.get(k);
            if (kept == null) {
                e.repeats = Math.max(1, e.repeats);
                seen.put(k, e);
                out.add(e);
            } else {
                kept.repeats += Math.max(1, e.repeats);
                kept.ts = Math.max(kept.ts, e.ts);
                removed++;
            }
        }
        if (removed > 0) {
            list.clear();
            list.addAll(out);
        }
        return removed;
    }

    public static boolean isExpired(Entry e, long now) {
        if ("menunggu".equals(e.status)) {
            return e.ts <= 0 || now - e.ts > PENDING_TTL_MS;
        }
        return e.ts > 0 && now - e.ts > DECIDED_TTL_MS;
    }

    /** Removes expired entries. Returns how many were removed. */
    public static int purgeExpired(List<Entry> list, long now) {
        int before = list.size();
        list.removeIf(e -> isExpired(e, now));
        return before - list.size();
    }

    /**
     * One-shot cleanup for stored entries: expiry first, then dedupe.
     * Returns total rows removed.
     */
    public static int migrate(List<Entry> list, long now) {
        return purgeExpired(list, now) + dedupe(list);
    }
}

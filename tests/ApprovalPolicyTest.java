package id.jek.museng;

import java.util.ArrayList;
import java.util.List;

/** Dedupe/expiry/migration logic for Approval Izin entries. */
public final class ApprovalPolicyTest {

    private static int passed;
    private static int failed;

    private static void check(String name, boolean cond) {
        if (cond) { passed++; }
        else { failed++; System.out.println("FAIL: " + name); }
    }

    private static ApprovalPolicy.Entry e(String title, String acct,
                                          String status, long ts) {
        return new ApprovalPolicy.Entry("id-" + title + ts, title,
                "detail", acct, status, ts);
    }

    public static void main(String[] args) {
        long now = 1_700_000_000_000L;

        // Duplicate pending card refreshes instead of stacking.
        List<ApprovalPolicy.Entry> list = new ArrayList<>();
        check("first add is new", ApprovalPolicy.addOrUpdate(list,
                e("Tinjau manual: upload", "a1", "menunggu", now)));
        check("second add deduped", !ApprovalPolicy.addOrUpdate(list,
                e("Tinjau manual: upload", "a1", "menunggu", now + 60_000)));
        check("third add deduped", !ApprovalPolicy.addOrUpdate(list,
                e("  Tinjau   manual: upload ", "a1", "menunggu",
                        now + 120_000)));
        check("one row only", list.size() == 1);
        check("repeats counted", list.get(0).repeats == 3);
        check("timestamp refreshed", list.get(0).ts == now + 120_000);

        // Different account or status is a different entry.
        check("other account separate", ApprovalPolicy.addOrUpdate(list,
                e("Tinjau manual: upload", "a2", "menunggu", now)));
        check("decided separate", ApprovalPolicy.addOrUpdate(list,
                e("Tinjau manual: upload", "a1", "disetujui", now)));
        check("three rows", list.size() == 3);

        // Refresh moves the entry to the front.
        ApprovalPolicy.addOrUpdate(list,
                e("Tinjau manual: upload", "a2", "menunggu", now + 1000));
        check("refreshed at front", "a2".equals(list.get(0).accountId));

        // Expiry: pending older than 1h goes, fresh stays; decided 7d.
        List<ApprovalPolicy.Entry> exp = new ArrayList<>();
        exp.add(e("lama menunggu", "a1", "menunggu", now - 61 * 60_000L));
        exp.add(e("baru menunggu", "a1", "menunggu", now - 59 * 60_000L));
        exp.add(e("tanpa waktu", "a1", "menunggu", 0));
        exp.add(e("log lama", "a1", "disetujui",
                now - 8L * 24 * 3600_000L));
        exp.add(e("log baru", "a1", "ditolak", now - 3600_000L));
        int purged = ApprovalPolicy.purgeExpired(exp, now);
        check("purged 3 expired", purged == 3);
        check("fresh entries kept", exp.size() == 2);

        // Migration: stored duplicates collapse, expired removed,
        // unrelated entries untouched.
        List<ApprovalPolicy.Entry> stored = new ArrayList<>();
        for (int i = 0; i < 36; i++) {
            stored.add(e("Tinjau manual: upload", "a1", "menunggu",
                    now - i * 60_000L));
        }
        stored.add(e("Tinjau manual: upload", "a1", "menunggu",
                now - 3 * 3600_000L)); // expired duplicate
        stored.add(e("Minta izin rilis", "a2", "menunggu", now - 1000));
        stored.add(e("Izin browser: mikrofon diizinkan", "a1",
                "disetujui", now - 2000));
        int removed = ApprovalPolicy.migrate(stored, now);
        check("migration removed duplicates+expired", removed == 36);
        check("migration leaves 3 rows", stored.size() == 3);
        check("merged repeats", stored.get(0).repeats == 36);
        check("newest ts kept", stored.get(0).ts == now);
        check("manual entry untouched",
                stored.stream().anyMatch(x ->
                        "Minta izin rilis".equals(x.title)));
        check("decided log untouched",
                stored.stream().anyMatch(x ->
                        "disetujui".equals(x.status)));

        // Migration is idempotent.
        check("second migration no-op",
                ApprovalPolicy.migrate(stored, now) == 0
                        && stored.size() == 3);

        System.out.println("ApprovalPolicyTest: " + passed + " passed, "
                + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}

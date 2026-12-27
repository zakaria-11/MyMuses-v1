package id.jek.museng;

import static id.jek.museng.WebPermissionPolicy.Decision.ASK;
import static id.jek.museng.WebPermissionPolicy.Decision.DENY;
import static id.jek.museng.WebPermissionPolicy.Decision.GRANT;
import static id.jek.museng.WebPermissionPolicy.Kind.CAMERA;
import static id.jek.museng.WebPermissionPolicy.Kind.GEOLOCATION;
import static id.jek.museng.WebPermissionPolicy.Kind.MIC;
import static id.jek.museng.WebPermissionPolicy.Kind.NOTIFICATION;
import static id.jek.museng.WebPermissionPolicy.Kind.OTHER;

/**
 * JVM harness for WebPermissionPolicy (izin browser v4.2.0).
 * Run: javac -d /tmp/wpp-test app/src/main/java/id/jek/museng/WebPermissionPolicy.java \
 *        tests/WebPermissionPolicyTest.java && java -cp /tmp/wpp-test id.jek.museng.WebPermissionPolicyTest
 */
public class WebPermissionPolicyTest {
    static int passed = 0;

    static void check(String name, boolean cond) {
        if (!cond) throw new AssertionError("FAIL: " + name);
        passed++;
        System.out.println("ok - " + name);
    }

    public static void main(String[] args) {
        String muse = "https://muse.ai";
        String www = "https://www.muse.ai";
        String evil = "https://muse.ai.evil.example";
        String sub = "https://api.muse.ai";
        String http = "http://muse.ai";
        String other = "https://example.com";

        // Mode tanya (default aman): mic/kamera selalu ditanya,
        // bahkan di muse.ai.
        check("ask mic muse.ai ditanya",
                WebPermissionPolicy.decide("ask", muse, MIC) == ASK);
        check("ask kamera situs lain ditanya",
                WebPermissionPolicy.decide("ask", other, CAMERA) == ASK);
        check("mode tidak dikenal = ask",
                WebPermissionPolicy.decide("ngawur", muse, MIC) == ASK);
        check("mode null = ask",
                WebPermissionPolicy.decide(null, muse, MIC) == ASK);

        // Mode muse: hanya https muse.ai/www yang auto-izinkan.
        check("muse mic muse.ai diizinkan",
                WebPermissionPolicy.decide("muse", muse, MIC) == GRANT);
        check("muse kamera www diizinkan",
                WebPermissionPolicy.decide("muse", www, CAMERA) == GRANT);
        check("muse situs lain tetap ditanya",
                WebPermissionPolicy.decide("muse", other, MIC) == ASK);
        check("muse subdomain api ditanya",
                WebPermissionPolicy.decide("muse", sub, MIC) == ASK);
        check("muse lookalike ditanya",
                WebPermissionPolicy.decide("muse", evil, MIC) == ASK);
        check("muse http ditanya",
                WebPermissionPolicy.decide("muse", http, MIC) == ASK);
        check("muse origin rusak ditanya",
                WebPermissionPolicy.decide("muse", "bukan url", MIC) == ASK);

        // Mode tolak: semua ditolak tanpa tanya.
        check("deny mic muse.ai ditolak",
                WebPermissionPolicy.decide("deny", muse, MIC) == DENY);
        check("deny kamera situs lain ditolak",
                WebPermissionPolicy.decide("deny", other, CAMERA) == DENY);

        // Geolocation tidak pernah otomatis, mode apa pun.
        check("geo ask ditolak",
                WebPermissionPolicy.decide("ask", muse, GEOLOCATION) == DENY);
        check("geo muse ditolak",
                WebPermissionPolicy.decide("muse", muse, GEOLOCATION) == DENY);
        check("geo deny ditolak",
                WebPermissionPolicy.decide("deny", muse, GEOLOCATION) == DENY);

        // Notifikasi web tidak punya jalur WebView: jujur ditolak.
        check("notifikasi muse ditolak (tanpa jalur WebView)",
                WebPermissionPolicy.decide("muse", muse, NOTIFICATION) == DENY);
        check("resource lain fail-closed",
                WebPermissionPolicy.decide("muse", muse, OTHER) == DENY);
        check("kind null fail-closed",
                WebPermissionPolicy.decide("muse", muse, null) == DENY);

        System.out.println("WEB_PERMISSION_POLICY_OK " + passed + " checks");
    }
}

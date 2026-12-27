package id.jek.museng;

import java.net.URI;
import java.util.Locale;

/**
 * Pure decision logic for automatic browser/site permissions
 * (v4.2.0). No Android dependencies so it can be unit-tested
 * on the JVM (tests/WebPermissionPolicyTest.java).
 *
 * Modes per account:
 *  - "ask"  (default, safest): mic/camera always ask with a
 *    dialog naming the origin; geolocation is denied.
 *  - "muse": mic/camera auto-granted ONLY for https muse.ai /
 *    www.muse.ai; every other origin is asked, never silently
 *    granted (audit H3 must not regress). Geolocation stays
 *    denied: precise location is sensitive, never automatic.
 *  - "deny": everything denied without asking.
 *
 * Web notifications have no WebView permission path on Android
 * (no onPermissionRequest resource for them), so they are
 * always DENY here rather than pretending to be handled.
 * Unknown resources are denied fail-closed.
 */
final class WebPermissionPolicy {

    enum Kind { MIC, CAMERA, GEOLOCATION, NOTIFICATION, OTHER }
    enum Decision { GRANT, ASK, DENY }

    static final String MODE_ASK = "ask";
    static final String MODE_MUSE = "muse";
    static final String MODE_DENY = "deny";

    private WebPermissionPolicy() { }

    static String normalizeMode(String mode) {
        if (MODE_MUSE.equals(mode)) return MODE_MUSE;
        if (MODE_DENY.equals(mode)) return MODE_DENY;
        return MODE_ASK;
    }

    /** Exact muse.ai hosts over https only; subdomains other
     *  than www do not auto-grant. */
    static boolean isMuseOrigin(String origin) {
        if (origin == null) return false;
        try {
            URI uri = new URI(origin.trim());
            if (!"https".equalsIgnoreCase(uri.getScheme())) return false;
            String host = uri.getHost();
            if (host == null) return false;
            host = host.toLowerCase(Locale.US);
            return host.equals("muse.ai") || host.equals("www.muse.ai");
        } catch (Exception e) {
            return false;
        }
    }

    static Decision decide(String mode, String origin, Kind kind) {
        String m = normalizeMode(mode);
        if (kind == null) return Decision.DENY;
        // Location and notifications are never automatic, in
        // any mode: location is sensitive, notifications have
        // no WebView grant path to automate honestly.
        if (kind == Kind.GEOLOCATION || kind == Kind.NOTIFICATION
                || kind == Kind.OTHER) {
            return Decision.DENY;
        }
        // MIC / CAMERA from here.
        if (MODE_DENY.equals(m)) return Decision.DENY;
        if (MODE_MUSE.equals(m) && isMuseOrigin(origin)) {
            return Decision.GRANT;
        }
        // ask mode, or muse mode on a foreign origin: a human
        // decides, with the origin named in the dialog.
        return Decision.ASK;
    }

    static String modeLabel(String mode) {
        switch (normalizeMode(mode)) {
            case MODE_MUSE: return "Izinkan muse.ai saja";
            case MODE_DENY: return "Tolak semua";
            default: return "Tanya dulu";
        }
    }
}

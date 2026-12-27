package id.jek.museng;

import android.net.Uri;

import java.util.Locale;

/** Decides what happens when a link is tapped inside an account tab.
 *  Every branch is total: unknown schemes are reported, never crashed on. */
public final class LinkPolicy {

    public enum Action {
        INTERNAL,       // load in the account tab (Muse + login hosts)
        EXTERNAL_WEB,   // http(s) outside Muse: browser or overlay tab
        EXTERNAL_APP,   // tel:, mailto:, intent:, whatsapp:, ...
        DOWNLOAD_BLOB,  // blob: / data: handled by the download path
        BLOCKED         // javascript:, file:, content:, about: handled by WebView
    }

    private LinkPolicy() { }

    private static boolean hostIs(String host, String domain) {
        return host != null && (host.equals(domain) || host.endsWith("." + domain));
    }

    /** Hosts that belong to the Muse session / its login flow.
     *  Exact login hosts only (M4): a random *.facebook.com or
     *  *.meta.com subdomain must not inherit the account tab. */
    public static boolean isSessionHost(String host) {
        if (host == null) return false;
        String h = host.toLowerCase(Locale.ROOT);
        return hostIs(h, "muse.ai")
                || h.equals("auth.meta.com")
                || h.equals("www.meta.com")
                || h.equals("www.facebook.com")
                || h.equals("m.facebook.com")
                || h.equals("www.instagram.com")
                || h.equals("meta.ai")
                || h.equals("www.meta.ai")
                || h.equals("accounts.google.com")
                || h.equals("accounts.youtube.com");
    }

    /** Schemes that may leave the app on a user tap without a dialog. */
    public static boolean isSafeExternalScheme(String scheme) {
        if (scheme == null) return false;
        switch (scheme.toLowerCase(Locale.ROOT)) {
            case "tel": case "mailto": case "sms": case "smsto":
            case "geo": case "market":
                return true;
            default:
                return false;
        }
    }

    public static Action decide(Uri uri) {
        if (uri == null) return Action.BLOCKED;
        String scheme = uri.getScheme();
        if (scheme == null) return Action.BLOCKED;
        scheme = scheme.toLowerCase(Locale.ROOT);
        switch (scheme) {
            case "https":
                return isSessionHost(uri.getHost())
                        ? Action.INTERNAL : Action.EXTERNAL_WEB;
            case "http":
                // Plain http to a session host gets upgraded by the caller;
                // anything else leaves the tab.
                return isSessionHost(uri.getHost())
                        ? Action.INTERNAL : Action.EXTERNAL_WEB;
            case "blob":
            case "data":
                return Action.DOWNLOAD_BLOB;
            case "about":
            case "javascript":
            case "file":
            case "content":
            case "view-source":
                return Action.BLOCKED;
            default:
                // tel, mailto, sms, geo, intent, market, whatsapp, tg, ...
                // Caller gates these on a user gesture and confirms
                // anything outside isSafeExternalScheme().
                return Action.EXTERNAL_APP;
        }
    }

    /** True when a main-frame URL points at a downloadable file
     *  rather than a page. muse.ai serves chat attachments inline
     *  (no Content-Disposition), so without this the WebView
     *  navigates to the file and renders binary as garbage text
     *  instead of firing the DownloadListener. */
    public static boolean isLikelyFileDownload(Uri uri) {
        if (uri == null) return false;
        String path = uri.getPath();
        if (path == null) return false;
        String p = path.toLowerCase(Locale.ROOT);
        String[] exts = {".apk", ".zip", ".rar", ".7z", ".tar", ".gz",
                ".tgz", ".pdf", ".doc", ".docx", ".xls", ".xlsx",
                ".ppt", ".pptx", ".csv", ".epub", ".mp3", ".wav",
                ".ogg", ".mp4", ".mov", ".mkv", ".webm", ".ics", ".vcf"};
        for (String ext : exts) if (p.endsWith(ext)) return true;
        // Attachment endpoints without a file extension in the path.
        return p.contains("/download/") || p.endsWith("/download")
                || p.contains("/attachments/") || p.contains("/attachment/");
    }

    public static Uri upgradeToHttps(Uri uri) {
        if (uri != null && "http".equalsIgnoreCase(uri.getScheme())) {
            return uri.buildUpon().scheme("https").build();
        }
        return uri;
    }

    /**
     * Initial URL for a (re)created account tab: the account's last
     * Muse page, so a sleeping account reopened for approve-all
     * lands on the chat holding the card instead of home (which
     * produced false NONE). Only plain https muse.ai URLs are
     * honoured; anything else falls back to home. String-parsed so
     * it is JVM-testable without android.net.Uri.
     */
    public static String startUrl(String lastUrl, String home) {
        if (lastUrl == null) return home;
        String u = lastUrl.trim();
        if (u.length() > 500 || u.contains(" ") || u.contains("\\")) {
            return home;
        }
        String lower = u.toLowerCase(Locale.ROOT);
        String[] prefixes = {"https://muse.ai", "https://www.muse.ai"};
        for (String prefix : prefixes) {
            if (lower.equals(prefix)) return u;
            if (lower.startsWith(prefix + "/")
                    || lower.startsWith(prefix + "?")
                    || lower.startsWith(prefix + "#")) {
                return u;
            }
        }
        return home;
    }

    /** Short human label for toasts, e.g. the host or scheme. */
    public static String describe(Uri uri) {
        if (uri == null) return "";
        String host = uri.getHost();
        if (host != null && !host.isEmpty()) return host;
        String scheme = uri.getScheme();
        return scheme == null ? "" : scheme + ":";
    }
}

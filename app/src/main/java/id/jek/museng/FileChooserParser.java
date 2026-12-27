package id.jek.museng;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Pure result parsing for the WebView file chooser (JVM-testable). */
public final class FileChooserParser {
    private FileChooserParser() { }

    private static final Map<String, String> EXT_MIME = new HashMap<>();
    static {
        String[][] pairs = {
            {"pdf", "application/pdf"}, {"doc", "application/msword"},
            {"docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"},
            {"xls", "application/vnd.ms-excel"},
            {"xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"},
            {"ppt", "application/vnd.ms-powerpoint"},
            {"pptx", "application/vnd.openxmlformats-officedocument.presentationml.presentation"},
            {"txt", "text/plain"}, {"md", "text/markdown"},
            {"csv", "text/csv"}, {"json", "application/json"},
            {"zip", "application/zip"}, {"png", "image/png"},
            {"jpg", "image/jpeg"}, {"jpeg", "image/jpeg"},
            {"gif", "image/gif"}, {"webp", "image/webp"},
            {"mp3", "audio/mpeg"}, {"wav", "audio/wav"},
            {"mp4", "video/mp4"}, {"mov", "video/quicktime"},
            {"apk", "application/vnd.android.package-archive"},
        };
        for (String[] pair : pairs) EXT_MIME.put(pair[0], pair[1]);
    }

    /**
     * Page accept types -> MIME list for ACTION_OPEN_DOCUMENT.
     * Extension entries (".pdf") are mapped, not dropped (audit
     * v4.3.0). An unknown extension returns an empty list meaning
     * "unrestricted": restricting to the known subset would block
     * the very file the page asked for.
     */
    public static List<String> acceptMimes(String[] accept) {
        LinkedHashSet<String> mimes = new LinkedHashSet<>();
        if (accept == null) return new ArrayList<>();
        for (String raw : accept) {
            if (raw == null) continue;
            for (String part : raw.split(",")) {
                String t = part.trim().toLowerCase(Locale.ROOT);
                if (t.isEmpty() || t.equals("*/*")) continue;
                if (t.contains("/")) {
                    mimes.add(t);
                } else if (t.startsWith(".")) {
                    String mime = EXT_MIME.get(t.substring(1));
                    if (mime == null) return new ArrayList<>();
                    mimes.add(mime);
                } else {
                    return new ArrayList<>();
                }
            }
        }
        return new ArrayList<>(mimes);
    }

    /**
     * Merge ClipData URIs and the single data URI, preserving order,
     * dropping null/empty and duplicates. Empty result means cancel.
     */
    public static List<String> merge(List<String> clipUris, String dataUri) {
        LinkedHashSet<String> out = new LinkedHashSet<>();
        if (clipUris != null) {
            for (String u : clipUris) {
                if (u != null && !u.trim().isEmpty()) out.add(u);
            }
        }
        if (dataUri != null && !dataUri.trim().isEmpty()) out.add(dataUri);
        return new ArrayList<>(out);
    }
}

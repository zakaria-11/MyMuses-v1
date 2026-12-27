package id.jek.museng;

/**
 * Gerbang ukuran pesan bridge (audit keamanan v4.3.1).
 *
 * Pesan biasa maks 64 KB. Hanya pesan yang field top-level
 * "type"-nya PERSIS "blob_download" yang boleh besar (base64
 * file maks 25 MB). Substring "blob_download" di mana pun —
 * di dalam data, label, atau type lain — tidak membuka gerbang:
 * type diekstrak dari struktur JSON top-level (kunci terakhir
 * menang, sama seperti JSONObject) dan dicocokkan eksak,
 * tanpa mem-parse payload besar ke objek.
 */
final class BridgeGatePolicy {

    static final int MAX_MESSAGE_CHARS = 65536;
    static final int MAX_DOWNLOAD_BYTES = 25 * 1024 * 1024;
    static final int MAX_BLOB_CHARS =
            (MAX_DOWNLOAD_BYTES / 3 + 1) * 4 + MAX_MESSAGE_CHARS;

    private BridgeGatePolicy() { }

    static boolean accepts(String json) {
        if (json == null) return false;
        if (json.length() <= MAX_MESSAGE_CHARS) return true;
        if (json.length() > MAX_BLOB_CHARS) return false;
        return "blob_download".equals(topLevelType(json));
    }

    /**
     * Nilai string field top-level "type" (yang terakhir bila
     * duplikat), atau null bila tidak ada/bukan string/JSON
     * rusak. Pemindaian iteratif melewati string bersarang
     * dengan escape, jadi "type" di dalam data tidak terhitung.
     */
    static String topLevelType(String json) {
        if (json == null) return null;
        int n = json.length();
        int i = skipWs(json, 0);
        if (i >= n || json.charAt(i) != '{') return null;
        i++;
        String found = null;
        while (true) {
            i = skipWs(json, i);
            if (i < n && json.charAt(i) == '}') return found;
            if (i >= n || json.charAt(i) != '"') return null;
            StringBuilder key = new StringBuilder();
            i = readString(json, i, key);
            if (i < 0) return null;
            i = skipWs(json, i);
            if (i >= n || json.charAt(i) != ':') return null;
            i = skipWs(json, i + 1);
            if (i >= n) return null;
            if (json.charAt(i) == '"') {
                StringBuilder val = new StringBuilder();
                i = readString(json, i, val);
                if (i < 0) return null;
                if ("type".equals(key.toString())) {
                    found = val.toString();
                }
            } else {
                if ("type".equals(key.toString())) found = null;
                i = skipValue(json, i);
                if (i < 0) return null;
            }
            i = skipWs(json, i);
            if (i < n && json.charAt(i) == ',') { i++; continue; }
            if (i < n && json.charAt(i) == '}') return found;
            return null;
        }
    }

    private static int skipWs(String s, int i) {
        while (i < s.length()) {
            char c = s.charAt(i);
            if (c != ' ' && c != '\t' && c != '\n' && c != '\r') break;
            i++;
        }
        return i;
    }

    /** Baca string JSON mulai di tanda kutip; -1 bila rusak. */
    private static int readString(String s, int i, StringBuilder out) {
        int n = s.length();
        i++; // kutip pembuka
        while (i < n) {
            char c = s.charAt(i);
            if (c == '"') return i + 1;
            if (c == '\\') {
                if (i + 1 >= n) return -1;
                char e = s.charAt(i + 1);
                switch (e) {
                    case '"': out.append('"'); i += 2; break;
                    case '\\': out.append('\\'); i += 2; break;
                    case '/': out.append('/'); i += 2; break;
                    case 'b': out.append('\b'); i += 2; break;
                    case 'f': out.append('\f'); i += 2; break;
                    case 'n': out.append('\n'); i += 2; break;
                    case 'r': out.append('\r'); i += 2; break;
                    case 't': out.append('\t'); i += 2; break;
                    case 'u': {
                        if (i + 5 >= n) return -1;
                        int code = 0;
                        for (int k = 0; k < 4; k++) {
                            int d = Character.digit(s.charAt(i + 2 + k), 16);
                            if (d < 0) return -1;
                            code = code * 16 + d;
                        }
                        out.append((char) code);
                        i += 6;
                        break;
                    }
                    default: return -1;
                }
            } else {
                out.append(c);
                i++;
            }
        }
        return -1;
    }

    /** Lewati satu nilai JSON non-string; -1 bila rusak. */
    private static int skipValue(String s, int i) {
        int n = s.length();
        char c = s.charAt(i);
        if (c == '{' || c == '[') {
            int depth = 0;
            while (i < n) {
                char ch = s.charAt(i);
                if (ch == '"') {
                    i = readString(s, i, new StringBuilder());
                    if (i < 0) return -1;
                    continue;
                }
                if (ch == '{' || ch == '[') depth++;
                else if (ch == '}' || ch == ']') {
                    depth--;
                    if (depth == 0) return i + 1;
                }
                i++;
            }
            return -1;
        }
        // Angka/true/false/null: sampai koma atau kurung tutup.
        while (i < n) {
            char ch = s.charAt(i);
            if (ch == ',' || ch == '}' || ch == ']'
                    || ch == ' ' || ch == '\t' || ch == '\n'
                    || ch == '\r') {
                return i;
            }
            i++;
        }
        return i;
    }
}

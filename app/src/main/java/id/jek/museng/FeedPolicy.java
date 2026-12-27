package id.jek.museng;

import java.util.ArrayList;
import java.util.List;

/** Feed aktivitas nyata (v1.1.0): hanya event app yang benar
 *  terjadi, bukan angka karangan. Ring buffer kecil, dedupe
 *  event beruntun yang sama. */
final class FeedPolicy {
    static final int MAX = 50;

    static final class Event {
        final String text;
        final long atMs;
        Event(String text, long atMs) {
            this.text = text == null ? "" : text.trim();
            this.atMs = atMs;
        }
    }

    static List<Event> add(List<Event> feed, String text, long atMs) {
        List<Event> out = new ArrayList<>();
        if (feed != null) out.addAll(feed);
        String t = text == null ? "" : text.trim();
        if (t.isEmpty()) return out;
        if (!out.isEmpty() && out.get(0).text.equals(t)) return out;
        out.add(0, new Event(t, atMs));
        while (out.size() > MAX) out.remove(out.size() - 1);
        return out;
    }

    private FeedPolicy() { }
}

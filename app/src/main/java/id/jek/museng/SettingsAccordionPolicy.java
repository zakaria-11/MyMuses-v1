package id.jek.museng;

import java.util.HashSet;
import java.util.Set;

/**
 * Setelan bertingkat accordion lazy (v4.4.0), logika murni.
 * Kategori dibuka/ditutup tanpa mengubah nilai apa pun; isi
 * kategori hanya dibangun saat pertama dibuka (lazy) dan
 * ringkasan nilai saat ini selalu terlihat di kepala kategori.
 */
final class SettingsAccordionPolicy {

    private SettingsAccordionPolicy() { }

    /** Balik keadaan buka satu kategori; kembalikan set baru. */
    static Set<String> toggle(Set<String> expanded, String key) {
        Set<String> next = new HashSet<>();
        if (expanded != null) next.addAll(expanded);
        if (key == null) return next;
        if (!next.remove(key)) next.add(key);
        return next;
    }

    static boolean isExpanded(Set<String> expanded, String key) {
        return expanded != null && key != null
                && expanded.contains(key);
    }

    /** Isi dibangun hanya saat kategori terbuka pertama kali. */
    static boolean shouldBuild(boolean expanded, boolean built) {
        return expanded && !built;
    }
}

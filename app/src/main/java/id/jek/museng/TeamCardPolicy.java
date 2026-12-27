package id.jek.museng;

import java.util.Set;

/** Kartu Tim per ruangan murni (v1.1.2): kosong dihitung per
 *  ruangan terpilih, keadaan buka/tutup per ruangan+kartu dan
 *  bisa ditutup lagi (toggle), bukan global sekali buka. */
final class TeamCardPolicy {
    private TeamCardPolicy() { }

    static String key(String roomId, String card) {
        return (roomId == null ? "" : roomId) + ":" + card;
    }

    static boolean isExpanded(Set<String> expanded, String roomId,
                              String card, boolean empty) {
        // Kartu berisi tampil terbuka secara bawaan; kartu kosong
        // menyusut sampai dibuka pengguna di ruangan itu.
        if (!empty) {
            return !expanded.contains(key(roomId, card) + ":closed");
        }
        return expanded.contains(key(roomId, card));
    }

    /** Toggle dua arah; kembalikan keadaan terbuka sesudahnya. */
    static boolean toggle(Set<String> expanded, String roomId,
                          String card, boolean empty) {
        String openKey = key(roomId, card);
        String closedKey = openKey + ":closed";
        if (isExpanded(expanded, roomId, card, empty)) {
            expanded.remove(openKey);
            if (!empty) expanded.add(closedKey);
            return false;
        }
        expanded.remove(closedKey);
        if (empty) expanded.add(openKey);
        return true;
    }
}

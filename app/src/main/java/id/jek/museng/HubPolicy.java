package id.jek.museng;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Logika murni HUB panel skala besar (v4.3.0), tanpa Android:
 * status jujur per panel, filter + pencarian, urutan panel,
 * hitungan strip, posisi antrean, progres warming up, keputusan
 * perpindahan akun, dan state gelembung akun. Satu sumber status
 * untuk HUB, rel perpindahan di layar akun, dan gelembung
 * melayang supaya ketiganya tidak pernah beda cerita.
 *
 * Status jujur: "online" hanya untuk sesi termuat yang sudah
 * terbukti login. Akun tidur tidak pernah diklaim online, dan
 * tidak ada persen token di sini.
 */
final class HubPolicy {

    /** Indikator skala model panel (51/100): bukan batas keras. */
    static final int CAPACITY_INDICATOR = 100;

    enum Status {
        PENDING, WORKING, NEEDS_LOGIN, QUEUED, WARMING,
        ONLINE, ONLINE_UNCHECKED, SLEEPING
    }

    enum Filter { ALL, ONLINE, WORKING, SLEEPING, PENDING }

    /** Satu panel akun: data mentah dari Store + runtime. */
    static final class Panel {
        final String id;
        final String name;
        final String note;
        final int color;
        final long lastActiveAt;
        final boolean loaded;
        final boolean authenticated;
        final boolean needsLogin;
        final boolean working;
        final boolean pendingApproval;
        /** 0 = tidak antre; 1..n = posisi antrean slot sesi. */
        final int queuePos;
        final boolean warming;
        final boolean automationOn;
        final String snippet;

        Panel(String id, String name, String note, int color,
              long lastActiveAt, boolean loaded, boolean authenticated,
              boolean needsLogin, boolean working, boolean pendingApproval,
              int queuePos, boolean warming, boolean automationOn,
              String snippet) {
            this.id = id == null ? "" : id;
            this.name = name == null ? "" : name;
            this.note = note == null ? "" : note;
            this.color = color;
            this.lastActiveAt = lastActiveAt;
            this.loaded = loaded;
            this.authenticated = authenticated;
            this.needsLogin = needsLogin;
            this.working = working;
            this.pendingApproval = pendingApproval;
            this.queuePos = Math.max(0, queuePos);
            this.warming = warming;
            this.automationOn = automationOn;
            this.snippet = snippet == null ? "" : snippet;
        }

        Status status() {
            if (pendingApproval) return Status.PENDING;
            if (working) return Status.WORKING;
            if (needsLogin) return Status.NEEDS_LOGIN;
            if (queuePos > 0) return Status.QUEUED;
            if (warming) return Status.WARMING;
            if (loaded && authenticated) return Status.ONLINE;
            if (loaded) return Status.ONLINE_UNCHECKED;
            return Status.SLEEPING;
        }

        /** Online jujur: sesi termuat dan terbukti login. Akun
         *  bekerja/izin menunggu yang termuat+login ikut online. */
        boolean online() {
            return loaded && authenticated && !needsLogin;
        }

        String statusLabel() {
            switch (status()) {
                case PENDING: return "● Izin menunggu";
                case WORKING: return "● Bekerja";
                case NEEDS_LOGIN: return "● Perlu login";
                case QUEUED: return "◐ Antre slot sesi #" + queuePos;
                case WARMING: return "◐ Warming up…";
                case ONLINE: return "● Online";
                case ONLINE_UNCHECKED: return "● Online (belum dicek)";
                default: return "○ Tidur";
            }
        }

        /** Kunci isi untuk DiffUtil: berubah bila tampilan berubah. */
        String contentKey() {
            return name + "|" + statusLabel() + "|" + snippet + "|"
                    + lastActiveAt + "|" + automationOn + "|" + color;
        }
    }

    static final class Counts {
        int total, online, working, pending, queued, warming,
                needsLogin, sleeping;
    }

    static Counts counts(List<Panel> panels) {
        Counts c = new Counts();
        if (panels == null) return c;
        c.total = panels.size();
        for (Panel p : panels) {
            if (p.online()) c.online++;
            switch (p.status()) {
                case WORKING: c.working++; break;
                case PENDING: c.pending++; break;
                case QUEUED: c.queued++; break;
                case WARMING: c.warming++; break;
                case NEEDS_LOGIN: c.needsLogin++; break;
                case SLEEPING: c.sleeping++; break;
                default: break;
            }
        }
        return c;
    }

    /** Prioritas urutan: izin menunggu dan bekerja di atas. */
    static int priority(Status s) {
        switch (s) {
            case PENDING: return 0;
            case WORKING: return 1;
            case NEEDS_LOGIN: return 2;
            case QUEUED: return 3;
            case WARMING: return 4;
            case ONLINE: return 5;
            case ONLINE_UNCHECKED: return 6;
            default: return 7;
        }
    }

    static boolean matches(Panel p, Filter filter, String query) {
        if (p == null) return false;
        switch (filter == null ? Filter.ALL : filter) {
            case ONLINE: if (!p.online()) return false; break;
            case WORKING:
                if (p.status() != Status.WORKING) return false;
                break;
            case SLEEPING:
                if (p.status() != Status.SLEEPING) return false;
                break;
            case PENDING:
                if (p.status() != Status.PENDING) return false;
                break;
            default: break;
        }
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) return true;
        return p.name.toLowerCase(Locale.ROOT).contains(q)
                || p.note.toLowerCase(Locale.ROOT).contains(q);
    }

    /** Filter + cari + urut. Tidak mengubah daftar masukan, jadi
     *  antrean/panaskan/approve-all yang berjalan tidak terganggu. */
    static List<Panel> visible(List<Panel> panels, Filter filter,
                               String query) {
        List<Panel> out = new ArrayList<>();
        if (panels != null) {
            for (Panel p : panels) {
                if (matches(p, filter, query)) out.add(p);
            }
        }
        Collections.sort(out, new Comparator<Panel>() {
            @Override
            public int compare(Panel x, Panel y) {
                int px = priority(x.status());
                int py = priority(y.status());
                if (px != py) return Integer.compare(px, py);
                if (x.queuePos != y.queuePos) {
                    return Integer.compare(x.queuePos, y.queuePos);
                }
                int byTime = Long.compare(y.lastActiveAt, x.lastActiveAt);
                if (byTime != 0) return byTime;
                return x.name.compareToIgnoreCase(y.name);
            }
        });
        return out;
    }

    /** Posisi antrean 1-based per id dari urutan antrean slot. */
    static Map<String, Integer> queuePositions(List<String> queueIds) {
        Map<String, Integer> out = new HashMap<>();
        if (queueIds == null) return out;
        int pos = 0;
        for (String id : queueIds) {
            pos++;
            if (id != null && !out.containsKey(id)) out.put(id, pos);
        }
        return out;
    }

    /** Strip status "Siap" jujur dashboard Akun (v4.3.3):
     *  menggantikan grid metrik + label "sehat" yang bisa
     *  bohong. Siap hanya akun termuat + terbukti login tanpa
     *  izin menunggu/perlu login; akun tidur/belum dicek tidak
     *  pernah dihitung siap. Sesi = tab termuat nyata. */
    static final class Strip {
        int ready, attention, pending, sessions, total;
    }

    static Strip strip(List<Panel> panels) {
        Strip s = new Strip();
        if (panels == null) return s;
        s.total = panels.size();
        for (Panel p : panels) {
            if (p.loaded) s.sessions++;
            if (p.pendingApproval) s.pending++;
            if (p.pendingApproval || p.needsLogin) s.attention++;
            if (p.online() && !p.pendingApproval) s.ready++;
        }
        return s;
    }

    static String capacityLabel(int total) {
        return Math.max(0, total) + "/" + CAPACITY_INDICATOR;
    }

    /** Progres warming up "x/y" jujur: x selesai dari y rencana. */
    static String warmProgress(int done, int total) {
        int t = Math.max(0, total);
        int d = Math.max(0, Math.min(done, t));
        return d + "/" + t;
    }

    // ---- Perpindahan akun model panel ----

    enum SwitchDecision { ALREADY_ACTIVE, OPEN_NOW, QUEUE }

    /**
     * Keputusan pindah akun: akun aktif tidak dibuka ulang, tab
     * parkir yang sudah termuat langsung ditampilkan apa adanya,
     * akun baru hanya dibuka bila slot preset mengizinkan
     * (canAdmit dari SessionPoolPolicy); selain itu antre, akun
     * bekerja tidak pernah dibuang demi perpindahan.
     */
    static SwitchDecision switchDecision(boolean targetIsActive,
                                         boolean targetLoaded,
                                         boolean canAdmit) {
        if (targetIsActive && targetLoaded) {
            return SwitchDecision.ALREADY_ACTIVE;
        }
        if (targetLoaded || canAdmit) return SwitchDecision.OPEN_NOW;
        return SwitchDecision.QUEUE;
    }

    // ---- State gelembung akun (panel melayang) ----

    /**
     * State gelembung: satu window panel saja (tidak menumpuk),
     * PIN terkunci memblokir buka akun dan tidak menampilkan nama,
     * ketuk gelembung akun = buka akun itu lalu panel menutup.
     */
    static final class BubbleState {
        boolean panelOpen;
        String selectedId;

        /** Ketuk bubble utama: buka/tutup panel, tidak menumpuk. */
        boolean togglePanel() {
            panelOpen = !panelOpen;
            return panelOpen;
        }

        void closePanel() { panelOpen = false; }

        /** Boleh menampilkan daftar gelembung akun? */
        boolean canShowAccounts(boolean pinLocked) {
            return panelOpen && !pinLocked;
        }

        /**
         * Ketuk satu gelembung akun. Mengembalikan id yang harus
         * dibuka, atau null bila PIN terkunci / panel tertutup.
         * Panel selalu menutup rapi setelah ketukan yang sah.
         */
        String tapAccount(String accountId, boolean pinLocked) {
            if (!panelOpen || pinLocked || accountId == null
                    || accountId.isEmpty()) {
                if (pinLocked) panelOpen = false;
                return null;
            }
            selectedId = accountId;
            panelOpen = false;
            return accountId;
        }
    }

    private HubPolicy() { }
}

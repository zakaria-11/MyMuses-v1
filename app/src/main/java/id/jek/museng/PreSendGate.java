package id.jek.museng;

import java.util.ArrayList;
import java.util.List;

/**
 * Gerbang Pra-Kirim Fail-Closed (v4.3.0, usulan Gem di Ruang
 * Tukar Ide): sebelum broadcast, diskusi, atau setujui-semua
 * menyentuh satu akun, sinyal nyata akun itu diverifikasi dulu.
 * Gagal satu syarat saja = akun dilewati dan alasannya dilaporkan;
 * tidak pernah lanjut buta. Sinyal yang tidak diketahui dianggap
 * gagal (fail-closed), bukan dianggap sehat.
 *
 * Dua fase:
 *  - PRE: sebelum akun dibuka (login diketahui sehat, guard
 *    sensitif menyala, slot sesi tersedia/termuat).
 *  - IN_PAGE: setelah halaman termuat, dari probe bridge
 *    (login terbukti, composer ada dan kosong untuk kirim;
 *    untuk setujui-semua kartu tidak sensitif).
 */
final class PreSendGate {

    enum Action { BROADCAST, DISCUSSION, APPROVE_ALL }
    enum Phase { PRE, IN_PAGE }

    /** Sinyal nyata satu akun; unknown = belum terbukti. */
    static final class Signals {
        boolean accountExists;
        /** Login terbukti sehat (authState authenticated/probe ok). */
        boolean loginVerified;
        /** Diketahui perlu login (sinyal negatif eksplisit). */
        boolean needsLogin;
        boolean guardSensitiveOn;
        /** Tab sudah termuat atau slot preset bisa menerima. */
        boolean slotAvailable;
        /** Probe bridge menjawab (fase IN_PAGE). */
        boolean probeKnown;
        boolean composerPresent;
        boolean composerEmpty;
        /** Kartu izin sensitif (setujui-semua, dari bridge). */
        boolean sensitiveCard;
        /** Akun sedang bekerja untuk tugas lain. */
        boolean working;
        boolean pendingApproval;
    }

    static final class Result {
        final boolean pass;
        final List<String> reasons;

        Result(List<String> reasons) {
            this.reasons = reasons;
            this.pass = reasons.isEmpty();
        }

        String reasonText() {
            return String.join("; ", reasons);
        }
    }

    static Result evaluate(Action action, Phase phase, Signals s) {
        List<String> fail = new ArrayList<>();
        if (s == null) {
            fail.add("sinyal akun tidak diketahui");
            return new Result(fail);
        }
        if (!s.accountExists) {
            fail.add("akun tidak ditemukan");
            return new Result(fail);
        }
        if (s.needsLogin) fail.add("perlu login ulang");
        if (!s.guardSensitiveOn) {
            fail.add("guard sensitif mati");
        }
        if (phase == Phase.PRE) {
            // Login harus terbukti sehat sebelum dibuka untuk
            // eksekusi otomatis; "belum dicek" bukan sehat.
            if (!s.needsLogin && !s.loginVerified) {
                fail.add("login belum terbukti sehat");
            }
            if (!s.slotAvailable) {
                fail.add("slot sesi penuh (akun bekerja tidak dibuang)");
            }
            return new Result(fail);
        }
        // IN_PAGE: hanya probe nyata yang dipercaya.
        if (!s.probeKnown) {
            fail.add("halaman/bridge belum terbukti siap");
            return new Result(fail);
        }
        if (!s.needsLogin && !s.loginVerified) {
            fail.add("login belum terbukti sehat");
        }
        if (action == Action.APPROVE_ALL) {
            if (s.sensitiveCard) {
                fail.add("kartu sensitif, tinjau manual");
            }
        } else {
            if (!s.composerPresent) {
                fail.add("kolom chat tidak ditemukan");
            } else if (!s.composerEmpty) {
                fail.add("kolom chat berisi draf, tidak ditimpa");
            }
            if (s.working) fail.add("akun sedang bekerja");
            if (action == Action.DISCUSSION && s.pendingApproval) {
                fail.add("kartu izin menunggu ditangani manual");
            }
        }
        return new Result(fail);
    }

    private PreSendGate() { }
}

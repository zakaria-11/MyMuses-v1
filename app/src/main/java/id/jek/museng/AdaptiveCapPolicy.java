package id.jek.museng;

/**
 * Cap sesi adaptif RAM (v4.4.0), logika murni.
 *
 * Aturan jujur:
 * - Cap efektif runtime saja; preset pengguna di Store/backup
 *   tidak pernah ditulis ulang oleh cap ini.
 * - Hanya menurunkan dari preset pengguna, tidak pernah menaikkan.
 * - Lantai 2 saat multi-profil supaya Diskusi 2 akun tetap bisa;
 *   mode kompatibilitas tetap 1.
 * - RAM tak dikenal (total & memoryClass kosong) kembali ke preset.
 * - Tekanan RAM memakai histeresis (masuk <350MB bebas, keluar
 *   >550MB) agar cap tidak berosilasi di sekitar ambang.
 */
final class AdaptiveCapPolicy {

    static final long GB = 1024L * 1024L * 1024L;
    static final long PRESSURE_ENTER_BYTES = 350L * 1024L * 1024L;
    static final long PRESSURE_EXIT_BYTES = 550L * 1024L * 1024L;
    static final int FLOOR_MULTI = 2;

    private AdaptiveCapPolicy() { }

    /** Cap perangkat dari total RAM; 0 = tak dikenal. */
    static int capForTotalRam(long totalRamBytes) {
        if (totalRamBytes <= 0) return 0;
        if (totalRamBytes <= 2 * GB + GB / 2) return 2;
        if (totalRamBytes <= 4 * GB + GB / 2) return 3;
        if (totalRamBytes <= 6 * GB + GB / 2) return 5;
        return 8;
    }

    /** Cap perangkat gabungan; 0 = tak dikenal sama sekali. */
    static int deviceCap(long totalRamBytes, boolean lowRamDevice,
                         int memoryClassMb, boolean lowPressure) {
        int cap = capForTotalRam(totalRamBytes);
        if (lowRamDevice) cap = cap == 0 ? 2 : Math.min(cap, 2);
        if (memoryClassMb > 0 && memoryClassMb <= 192) {
            cap = cap == 0 ? 2 : Math.min(cap, 2);
        } else if (memoryClassMb > 0 && memoryClassMb <= 256
                && cap > 3) {
            cap = 3;
        }
        if (lowPressure && cap > FLOOR_MULTI) cap--;
        return cap;
    }

    /** Histeresis tekanan: keadaan lama dipertahankan di pita
     *  antara ambang masuk dan keluar. avail tak dikenal (<=0)
     *  tidak mengubah keadaan. */
    static boolean lowPressure(boolean previous, long availBytes) {
        if (availBytes <= 0) return previous;
        if (availBytes < PRESSURE_ENTER_BYTES) return true;
        if (availBytes > PRESSURE_EXIT_BYTES) return false;
        return previous;
    }

    /**
     * Cap efektif = clamp(preset, cap perangkat), lantai diskusi.
     * Tidak pernah di atas preset pengguna.
     */
    static int effectiveCap(int preset, int deviceCap,
                            boolean multiProfile) {
        if (!multiProfile) return 1;
        int user = SessionPoolPolicy.clamp(preset);
        if (deviceCap <= 0) return user;
        int capped = Math.min(user, deviceCap);
        return Math.max(Math.min(FLOOR_MULTI, user), capped);
    }

    /** True bila preset pengguna sedang diturunkan cap RAM. */
    static boolean isClamped(int preset, int deviceCap,
                             boolean multiProfile) {
        return multiProfile
                && effectiveCap(preset, deviceCap, true)
                        < SessionPoolPolicy.clamp(preset);
    }
}

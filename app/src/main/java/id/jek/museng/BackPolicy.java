package id.jek.museng;

/**
 * Keputusan tombol kembali sistem/gestur (v4.3.0, bug Aja:
 * "klik kembali, yang kembali adalah yang di dalam chat bukan
 * menu muse"). Dari layar akun (Web) kembali ke menu My Muses
 * (HUB), BUKAN mundur riwayat halaman chat di WebView. Mundur/
 * maju riwayat web hanya lewat toolbar pill Web. Overlay dan
 * bilah cari tertutup dulu; HUB berperilaku keluar normal.
 */
final class BackPolicy {

    enum Screen { ACCOUNTS, TEAM, PROMPTS, SETTINGS, BROWSER }

    enum Decision {
        FINISH_CRASH, IGNORE_LOCKED, CLOSE_OVERLAY, CLOSE_FIND, CLOSE_DOCK, WEB_BACK,
        TO_HUB, TO_ACCOUNTS, EXIT
    }

    static Decision decide(boolean crashScreen, boolean locked,
                           boolean overlayOpen, boolean findBarVisible,
                           Screen screen) {
        return decide(crashScreen, locked, overlayOpen,
                findBarVisible, screen, true, false);
    }

    static Decision decide(boolean crashScreen, boolean locked,
                           boolean overlayOpen, boolean findBarVisible,
                           Screen screen, boolean teamHubMode) {
        return decide(crashScreen, locked, overlayOpen,
                findBarVisible, screen, teamHubMode, false);
    }

    static Decision decide(boolean crashScreen, boolean locked,
                           boolean overlayOpen, boolean findBarVisible,
                           Screen screen, boolean teamHubMode,
                           boolean dockOpen) {
        return decide(crashScreen, locked, overlayOpen,
                findBarVisible, screen, teamHubMode, dockOpen, false);
    }

    static Decision decide(boolean crashScreen, boolean locked,
                           boolean overlayOpen, boolean findBarVisible,
                           Screen screen, boolean teamHubMode,
                           boolean dockOpen, boolean webCanGoBack) {
        if (crashScreen) return Decision.FINISH_CRASH;
        if (locked) return Decision.IGNORE_LOCKED;
        if (overlayOpen) return Decision.CLOSE_OVERLAY;
        if (screen == Screen.BROWSER && dockOpen) {
            return Decision.CLOSE_DOCK;
        }
        if (screen == Screen.BROWSER && findBarVisible) {
            return Decision.CLOSE_FIND;
        }
        switch (screen == null ? Screen.ACCOUNTS : screen) {
            case BROWSER:
                // Full-bleed v1.1.3: menu gelembung tutup dulu
                // (CLOSE_DOCK di atas), lalu riwayat Web, lalu HUB.
                return webCanGoBack ? Decision.WEB_BACK
                        : Decision.TO_HUB;
            case TEAM:
                // Ruang Tim kembali ke HUB dulu; HUB keluar normal.
                return teamHubMode ? Decision.EXIT : Decision.TO_HUB;
            case ACCOUNTS:
                return Decision.EXIT;
            default:
                return Decision.TO_ACCOUNTS;
        }
    }

    private BackPolicy() { }
}

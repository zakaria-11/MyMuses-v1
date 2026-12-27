package id.jek.museng;

/** Tata letak menara mini murni (v1.1.2): tier menurut jumlah
 *  akun; kolom tidak pernah melebihi jumlah akun (2 akun bukan
 *  grid 4 kolom berjendela mungil tanpa label). */
final class TowerLayoutPolicy {
    enum Tier { EMPTY, FLOORS, GRID_2X2, COLS_4, COLS_6_8, TILES }

    static final class Layout {
        final Tier tier;
        final int cols;
        final int rows;
        final int visible;
        final int overflow;
        Layout(Tier tier, int cols, int rows, int visible,
               int overflow) {
            this.tier = tier;
            this.cols = cols;
            this.rows = rows;
            this.visible = visible;
            this.overflow = overflow;
        }
    }

    private TowerLayoutPolicy() { }

    static Layout layout(int n) {
        if (n <= 0) return new Layout(Tier.EMPTY, 1, 1, 0, 0);
        if (n <= 2) return new Layout(Tier.FLOORS, 1, n, n, 0);
        if (n <= 4) return new Layout(Tier.GRID_2X2, 2, 2, n, 0);
        if (n <= 8) {
            return new Layout(Tier.COLS_4, 4,
                    (n + 3) / 4, n, 0);
        }
        if (n <= 24) {
            int cols = n <= 12 ? 6 : 8;
            return new Layout(Tier.COLS_6_8, cols,
                    (n + cols - 1) / cols, n, 0);
        }
        int visible = 24;
        return new Layout(Tier.TILES, 8, 3, visible, n - visible);
    }

    /** Tinggi shrink-wrap per tier (dp), bukan tetap 190. */
    static int heightDp(int n) {
        Layout l = layout(n);
        switch (l.tier) {
            case EMPTY: return 64;
            case FLOORS: return 16 + l.rows * 64;
            case GRID_2X2: return 16 + l.rows * 64;
            case COLS_4: return 16 + l.rows * 56;
            case COLS_6_8: return 16 + l.rows * 44;
            default: return 16 + 3 * 44 + 24;
        }
    }
}

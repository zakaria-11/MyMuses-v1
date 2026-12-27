package id.jek.museng;

/** Chip filter muat layar 360dp (v1.1.5): padding/font kecil,
 *  label pendek, peek tepi 24dp bila tetap scroll. */
final class ChipLayoutPolicy {
    static final int FONT_SP = 12;
    static final int PADDING_X_DP = 10;
    static final int PEEK_DP = 24;
    static final int GAP_DP = 6;
    static final int PAGE_PADDING_DP = 32;

    private ChipLayoutPolicy() { }

    static String label(String raw) {
        return "Ter-pin".equals(raw) ? "Pin" : raw;
    }

    // Estimasi lebar konservatif 7dp/karakter pada 12sp.
    static int rowWidthDp(String[] labels) {
        int w = 0;
        for (String raw : labels) {
            w += label(raw).length() * 7 + PADDING_X_DP * 2 + GAP_DP;
        }
        return w;
    }

    static boolean fits(int screenDp, String[] labels) {
        return rowWidthDp(labels) + PAGE_PADDING_DP <= screenDp;
    }

    static boolean wrapsFit(int screenDp, String[] labels, int perRow) {
        for (int i = 0; i < labels.length; i += perRow) {
            int n = Math.min(perRow, labels.length - i);
            String[] part = new String[n];
            System.arraycopy(labels, i, part, 0, n);
            if (!fits(screenDp, part)) return false;
        }
        return true;
    }
}

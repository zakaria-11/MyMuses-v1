package id.jek.museng;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Small programmatic-UI helpers + theme palette (light/dark). */
public final class Ui {

    public static final class Palette {
        public final boolean dark;
        public final int bg, surface, surfaceAlt, text, muted, border, accent, accent2, onAccent, danger, ok, warn;
        /** Token lampu Menara Lampu (v1.1.0). */
        public final int lampOnline, lampWork, lampLogin, lampQueue;

        public static final String[] PRESET_NAMES = {
                "Emerald", "Violet", "Sunset", "Ocean", "Paper",
                "Monitor Gelap", "Monitor Terang"
        };

        Palette(boolean dark) {
            this(dark ? 0 : 4, 100);
        }

        /** preset 0-3 dark variants, 4 light. alphaPercent = UI opacity over wallpaper. */
        Palette(int preset, int alphaPercent) {
            // v1.2.1 anti-ghosting: permukaan palette SELALU opak
            // penuh. alphaPercent wallpaper tidak boleh membuat
            // bg/surface/surfaceAlt translusen (tint alpha di
            // scroll = teks dobel). Warna dicampur opak, bukan alpha.
            int a = 255;
            switch (preset) {
                case 1: // Violet
                    dark = true;
                    bg = withAlpha(0xFF14101F, a); surface = withAlpha(0xFF201A33, a);
                    surfaceAlt = withAlpha(0xFF2B2344, a); text = 0xFFF4F1FF;
                    muted = 0xFFA79FC0; border = 0xFF3A3057;
                    accent = 0xFFA78BFA; accent2 = 0xFFF472B6; onAccent = 0xFF1E1033;
                    danger = 0xFFF87171; ok = 0xFF34D399; warn = 0xFFFBBF24;
                    break;
                case 2: // Sunset
                    dark = true;
                    bg = withAlpha(0xFF1B1210, a); surface = withAlpha(0xFF2A1B16, a);
                    surfaceAlt = withAlpha(0xFF3A261D, a); text = 0xFFFFF4EC;
                    muted = 0xFFC4A794; border = 0xFF4A3226;
                    accent = 0xFFFB923C; accent2 = 0xFFF43F5E; onAccent = 0xFF2A1200;
                    danger = 0xFFF87171; ok = 0xFF4ADE80; warn = 0xFFFACC15;
                    break;
                case 3: // Ocean
                    dark = true;
                    bg = withAlpha(0xFF0B1622, a); surface = withAlpha(0xFF12253A, a);
                    surfaceAlt = withAlpha(0xFF1A3350, a); text = 0xFFEDF6FF;
                    muted = 0xFF93AEC7; border = 0xFF24425F;
                    accent = 0xFF38BDF8; accent2 = 0xFF2DD4BF; onAccent = 0xFF03202E;
                    danger = 0xFFF87171; ok = 0xFF34D399; warn = 0xFFFBBF24;
                    break;
                case 4: // Paper (light)
                    dark = false;
                    bg = withAlpha(0xFFF6F7F8, a); surface = withAlpha(0xFFFFFFFF, a);
                    surfaceAlt = withAlpha(0xFFECEEF0, a); text = 0xFF17191C;
                    muted = 0xFF66707C; border = 0xFFE1E5E9;
                    accent = 0xFF0F766E; accent2 = 0xFF2563EB; onAccent = 0xFFFFFFFF;
                    danger = 0xFFDC2626; ok = 0xFF059669; warn = 0xFFD97706;
                    break;
                case 5: // Monitor Gelap: hitam/navy + teal,
                    // oranye hanya perhatian, merah hanya kritis.
                    dark = true;
                    bg = withAlpha(0xFF0E1420, a);
                    surface = withAlpha(0xFF182233, a);
                    surfaceAlt = withAlpha(0xFF22314A, a);
                    text = 0xFFF2F7FA; muted = 0xFFA8B8C4;
                    border = 0xFF22344A;
                    accent = 0xFF8AC6FF; accent2 = 0xFF7AB8FF;
                    onAccent = 0xFF0E1420;
                    danger = 0xFFFF9A8A; ok = 0xFF7BD88F;
                    warn = 0xFFFFD98A;
                    break;
                case 6: // Monitor Terang: krem + hijau tua.
                    dark = false;
                    bg = withAlpha(0xFFF7F3EA, a);
                    surface = withAlpha(0xFFFFFDF7, a);
                    surfaceAlt = withAlpha(0xFFEFE7D8, a);
                    text = 0xFF1C2420; muted = 0xFF556158;
                    border = 0xFFD8CDB8;
                    accent = 0xFF166534; accent2 = 0xFF0F766E;
                    onAccent = 0xFFFFFFFF;
                    danger = 0xFFB91C1C; ok = 0xFF15803D;
                    warn = 0xFFB45309;
                    break;
                default: // Emerald
                    dark = true;
                    bg = withAlpha(0xFF0E1512, a); surface = withAlpha(0xFF18211C, a);
                    surfaceAlt = withAlpha(0xFF22302A, a); text = 0xFFF0F7F2;
                    muted = 0xFF9DB4A8; border = 0xFF2C3E35;
                    accent = 0xFFA3E635; accent2 = 0xFF2DD4BF; onAccent = 0xFF16240A;
                    danger = 0xFFF87171; ok = 0xFF4ADE80; warn = 0xFFFBBF24;
                    break;
            }
            // Lampu mengikuti preset; Monitor memakai token persis
            // di bawah lewat cabang preset 5/6 yang menimpa nilai ini
            // tidak bisa (final), jadi token dipilih di sini.
            if (preset == 5) {
                lampOnline = 0xFF7BD88F; lampWork = 0xFFFFD98A;
                lampLogin = 0xFFFF9A8A; lampQueue = 0xFF7AB8FF;
            } else if (preset == 6) {
                lampOnline = 0xFF166534; lampWork = 0xFF92400E;
                lampLogin = 0xFFB91C1C; lampQueue = 0xFF1D4ED8;
            } else {
                lampOnline = ok; lampWork = warn;
                lampLogin = danger; lampQueue = accent2;
            }
        }

        private static int withAlpha(int color, int alpha) {
            return (alpha << 24) | (color & 0x00FFFFFF);
        }
    }

    public static final int[] AVATAR_COLORS = {
            0xFF0F766E, 0xFF2563EB, 0xFF7C3AED, 0xFFDB2777,
            0xFFEA580C, 0xFF0891B2, 0xFF65A30D, 0xFFB45309,
            0xFF4F46E5, 0xFFBE185D
    };


    /** Ripple untuk permukaan custom (v1.1.0): semua kartu/baris
     *  ketuk memakai ini, bukan background polos tanpa umpan balik. */
    public static RippleDrawable ripple(int fill, int stroke,
                                        float radiusDp, Context ctx,
                                        int rippleColor) {
        GradientDrawable content = rounded(fill, stroke, radiusDp, ctx);
        GradientDrawable mask = rounded(0xFFFFFFFF, 0, radiusDp, ctx);
        return new RippleDrawable(
                ColorStateList.valueOf(rippleColor), content, mask);
    }

    /** Titik status lampu kecil. */
    public static View statusDot(Context ctx, int color, int sizeDp) {
        View v = new View(ctx);
        int size = dp(ctx, sizeDp);
        v.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        v.setBackground(circle(color));
        return v;
    }

    private Ui() { }

    // Font bundel prototipe ruang (v1.2.0): Plus Jakarta Sans UI +
    // JetBrains Mono label teknis, OFL disertakan di assets/fonts.
    // Fallback aman ke font sistem bila asset gagal dimuat.
    private static Typeface jakarta;
    private static Typeface jakartaBold;
    private static Typeface mono;
    private static Typeface monoBold;
    private static boolean fontsTried;

    private static void loadFonts(Context ctx) {
        if (fontsTried) return;
        fontsTried = true;
        try {
            Typeface base = Typeface.createFromAsset(ctx.getAssets(),
                    "fonts/PlusJakartaSans.ttf");
            jakarta = Typeface.create(base, 400, false);
            jakartaBold = Typeface.create(base, 700, false);
        } catch (Throwable ignored) {
            jakarta = Typeface.DEFAULT;
            jakartaBold = Typeface.DEFAULT_BOLD;
        }
        try {
            Typeface base = Typeface.createFromAsset(ctx.getAssets(),
                    "fonts/JetBrainsMono.ttf");
            mono = Typeface.create(base, 400, false);
            monoBold = Typeface.create(base, 700, false);
        } catch (Throwable ignored) {
            mono = Typeface.MONOSPACE;
            monoBold = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD);
        }
    }

    public static Typeface uiFont(Context ctx, boolean bold) {
        loadFonts(ctx);
        return bold ? jakartaBold : jakarta;
    }

    public static Typeface monoFont(Context ctx, boolean bold) {
        loadFonts(ctx);
        return bold ? monoBold : mono;
    }

    /** Label teknis uppercase JetBrains Mono prototipe. */
    public static TextView monoLabel(Context ctx, String s, float sizeSp,
                                     int color) {
        TextView t = new TextView(ctx);
        t.setText(s.toUpperCase(java.util.Locale.ROOT));
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
        t.setTextColor(color);
        t.setTypeface(monoFont(ctx, true));
        t.setLetterSpacing(0.08f);
        return t;
    }

    public static int dp(Context ctx, float v) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, v, ctx.getResources().getDisplayMetrics()));
    }

    /** Warna isi dipaksa buram (v1.1.2 anti-ghosting): palette
     *  translusen di atas wallpaper membuat piksel scroll lama
     *  membayang. Transparan penuh (0) tetap transparan. */
    public static int opaqueFill(int fill) {
        return fill == 0 ? 0 : 0xFF000000 | (fill & 0x00FFFFFF);
    }

    public static GradientDrawable rounded(int fill, int stroke, float radiusDp, Context ctx) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(opaqueFill(fill));
        d.setCornerRadius(dp(ctx, radiusDp));
        if (stroke != 0) d.setStroke(Math.max(1, dp(ctx, 1)), stroke);
        return d;
    }

    /** Gradien identitas hero/kartu (v1.2.0 design nyata). */
    public static GradientDrawable gradient(int c1, int c2, float radiusDp, Context ctx) {
        GradientDrawable d = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{opaqueFill(c1), opaqueFill(c2)});
        d.setCornerRadius(dp(ctx, radiusDp));
        return d;
    }
    /** Campur warna identitas ke permukaan (kartu berwarna). */
    public static int tint(int base, int color, float ratio) {
        int r=(int)(Color.red(base)*(1-ratio)+Color.red(color)*ratio);
        int g=(int)(Color.green(base)*(1-ratio)+Color.green(color)*ratio);
        int b=(int)(Color.blue(base)*(1-ratio)+Color.blue(color)*ratio);
        return 0xFF000000|(r<<16)|(g<<8)|b;
    }
    public static GradientDrawable circle(int fill) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(opaqueFill(fill));
        return d;
    }

    public static TextView text(Context ctx, String s, float sizeSp, int color, boolean bold) {
        TextView t = new TextView(ctx);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
        t.setTextColor(color);
        t.setTypeface(uiFont(ctx, bold));
        return t;
    }

    public static LinearLayout column(Context ctx) {
        LinearLayout l = new LinearLayout(ctx);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    public static LinearLayout row(Context ctx) {
        LinearLayout l = new LinearLayout(ctx);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    public static View spacer(Context ctx, int heightDp) {
        View v = new View(ctx);
        v.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, heightDp)));
        return v;
    }

    public static LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    public static LinearLayout.LayoutParams wrapWrap() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    public static LinearLayout.LayoutParams weight() {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    }

    /** Avatar: colored circle with the first letter of the account name. */
    public static TextView avatar(Context ctx, String name, int color, int sizeDp) {
        TextView t = new TextView(ctx);
        String letter = "?";
        if (name != null) {
            String trimmed = name.trim();
            if (!trimmed.isEmpty()) letter = trimmed.substring(0, 1).toUpperCase();
        }
        t.setText(letter);
        t.setTextColor(Color.WHITE);
        t.setTypeface(uiFont(ctx, true));
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeDp * 0.42f);
        t.setGravity(Gravity.CENTER);
        t.setBackground(circle(color));
        int size = dp(ctx, sizeDp);
        t.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        return t;
    }

    public static String relativeTime(long thenMs) {
        if (thenMs <= 0) return "belum pernah dibuka";
        long diff = System.currentTimeMillis() - thenMs;
        if (diff < 60_000) return "baru saja";
        if (diff < 3_600_000) return (diff / 60_000) + " mnt lalu";
        if (diff < 86_400_000) return (diff / 3_600_000) + " jam lalu";
        if (diff < 7L * 86_400_000) return (diff / 86_400_000) + " hari lalu";
        return new java.text.SimpleDateFormat("d MMM yyyy", new java.util.Locale("id", "ID"))
                .format(new java.util.Date(thenMs));
    }

    public static String formatBytes(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format("%.0f KB", bytes / 1024.0);
        if (bytes < 1024L * 1024 * 1024) return String.format("%.1f MB", bytes / 1048576.0);
        return String.format("%.2f GB", bytes / 1073741824.0);
    }
}

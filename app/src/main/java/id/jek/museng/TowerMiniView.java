package id.jek.museng;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;

import java.util.ArrayList;
import java.util.List;

/** Menara mini satu custom view canvas (v1.1.2): tata letak dari
 *  TowerLayoutPolicy — EMPTY teks CTA, FLOORS 1-2 lantai besar
 *  (avatar lingkaran 44dp warna akun + inisial + nama + status
 *  teks + lampu), GRID/COLS jendela + inisial, TILES 24 terlihat
 *  + overflow "+n akun lain". Ketuk sel membuka akun itu.
 *
 *  Status jujur HubPolicy: tidur = outline stroke tanpa isi,
 *  ONLINE_UNCHECKED = alpha separuh, WORKING/WARMING = pulse
 *  dari heartbeat bersama Anim lewat proxy View anak yang
 *  terdaftar registerPulse (tanpa animator baru). Proxy anak
 *  ikut detach bersama menara, jadi registry Anim bersih sendiri
 *  saat render ulang membuat menara baru. */
final class TowerMiniView extends FrameLayout {
    interface OnWindowTap { void onTap(String accountId); }

    private final TextPaint paint =
            new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private List<HubPolicy.Panel> panels = new ArrayList<>();
    private Ui.Palette pal;
    private OnWindowTap listener;
    private final List<RectF> hitRects = new ArrayList<>();
    private final List<String> hitIds = new ArrayList<>();

    private Anim anim;
    private boolean pulseAllowed;
    private int maxPulse;
    /** Pool proxy pulse; proxy ke-i melayani panel pulsing ke-i. */
    private final List<View> pulseProxies = new ArrayList<>();
    private int registeredProxies;

    TowerMiniView(Context ctx) {
        super(ctx);
        setClickable(true);
        setWillNotDraw(false);
        setContentDescription("Menara akun, ketuk sel untuk membuka akun");
    }

    void setData(List<HubPolicy.Panel> panels, Ui.Palette pal,
                 OnWindowTap listener) {
        this.panels = panels == null ? new ArrayList<>() : panels;
        this.pal = pal;
        this.listener = listener;
        setContentDescription("Menara " + this.panels.size()
                + " akun, ketuk sel untuk membuka akun");
        syncPulse();
        requestLayout();
        invalidate();
    }

    /** Pulse hanya bila diizinkan pemilik (foreground, tanpa
     *  keyboard, animasi tidak dikurangi) dan dibatasi maxPulse
     *  sel; selebihnya statis. Heartbeat tetap milik Anim. */
    void setAnim(Anim anim, boolean pulseAllowed, int maxPulse) {
        this.anim = anim;
        this.pulseAllowed = pulseAllowed;
        this.maxPulse = Math.max(0, maxPulse);
        syncPulse();
        invalidate();
    }

    private void syncPulse() {
        registeredProxies = 0;
        if (anim == null || !pulseAllowed || maxPulse == 0) return;
        int pulsing = 0;
        for (HubPolicy.Panel p : panels) {
            if (isPulsing(p)) pulsing++;
        }
        int need = Math.min(Math.min(maxPulse, pulsing),
                MotionPolicy.PULSE_REGISTRY_MAX);
        while (pulseProxies.size() < need) {
            View proxy = new View(getContext()) {
                @Override
                public void setAlpha(float alpha) {
                    float before = getAlpha();
                    super.setAlpha(alpha);
                    if (pulseAllowed
                            && Math.abs(alpha - before) > 0.01f) {
                        TowerMiniView.this.invalidate();
                    }
                }
            };
            proxy.setVisibility(GONE);
            addView(proxy, new LayoutParams(1, 1));
            pulseProxies.add(proxy);
        }
        for (int i = 0; i < need; i++) {
            // registerPulse dedupe + hormati batas registry;
            // proxy yang tidak terdaftar alpha-nya tetap 1
            // (sel statis), bukan error.
            anim.registerPulse(pulseProxies.get(i));
        }
        registeredProxies = need;
    }

    private static boolean isPulsing(HubPolicy.Panel p) {
        HubPolicy.Status s = p.status();
        return s == HubPolicy.Status.WORKING
                || s == HubPolicy.Status.WARMING;
    }

    /** Alpha pulse panel pulsing ke-index; 1 bila tidak pulse. */
    private float pulseAlpha(int pulsingIndex) {
        if (!pulseAllowed || pulsingIndex >= registeredProxies) {
            return 1f;
        }
        return pulseProxies.get(pulsingIndex).getAlpha();
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int desiredW = MeasureSpec.getSize(wSpec);
        if (desiredW <= 0) desiredW = Ui.dp(getContext(), 320);
        int desiredH = Ui.dp(getContext(),
                TowerLayoutPolicy.heightDp(panels.size()));
        setMeasuredDimension(resolveSize(desiredW, wSpec),
                resolveSize(desiredH, hSpec));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r,
                            int b) {
        for (View proxy : pulseProxies) {
            proxy.layout(0, 0, 1, 1);
        }
    }

    private int lampColor(HubPolicy.Panel p) {
        switch (p.status()) {
            case WORKING: case WARMING: return pal.lampWork;
            case NEEDS_LOGIN: case PENDING: return pal.lampLogin;
            case QUEUED: return pal.lampQueue;
            case ONLINE: return pal.lampOnline;
            default: return pal.muted;
        }
    }

    /** v1.2.1: faktor redup dicampur OPAK ke permukaan menara,
     *  bukan alpha (alpha di scroll = ghosting). Hasil alpha 255. */
    private int withAlphaFactor(int color, float factor) {
        float f = Math.max(0f, Math.min(1f, factor));
        return Ui.tint(Ui.opaqueFill(pal.surfaceAlt),
                Ui.opaqueFill(color), f);
    }

    private static String initial(HubPolicy.Panel p) {
        String name = p.name.trim();
        return name.isEmpty() ? "?"
                : name.substring(0, 1).toUpperCase();
    }

    /** Label status tanpa glyph lampu di depan ("● Bekerja"
     *  menjadi "Bekerja"); lampu digambar terpisah. */
    private static String statusText(HubPolicy.Panel p) {
        String label = p.statusLabel();
        int sp = label.indexOf(' ');
        return sp > 0 ? label.substring(sp + 1) : label;
    }

    private float dp(float v) { return Ui.dp(getContext(), v); }

    private void drawCenteredText(Canvas canvas, String text,
                                  float cx, float cy) {
        Paint.FontMetrics fm = paint.getFontMetrics();
        canvas.drawText(text, cx,
                cy - (fm.ascent + fm.descent) / 2f, paint);
    }

    /** Lampu status: tidur outline stroke, selain itu isi warna
     *  lampu dengan faktor alpha (separuh / pulse). */
    private void drawLamp(Canvas canvas, float cx, float cy,
                          float radius, HubPolicy.Panel p,
                          float alphaFactor) {
        if (p.status() == HubPolicy.Status.SLEEPING) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Ui.opaqueFill(pal.surfaceAlt));
            canvas.drawCircle(cx, cy, radius, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(1f, dp(1.2f)));
            paint.setColor(pal.muted);
            canvas.drawCircle(cx, cy, radius, paint);
            return;
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(withAlphaFactor(lampColor(p), alphaFactor));
        canvas.drawCircle(cx, cy, radius, paint);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        hitRects.clear();
        hitIds.clear();
        if (pal == null) return;
        float pad = dp(8);
        float w = getWidth();
        float h = getHeight();
        // Badan menara: permukaan buram (anti-ghosting).
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Ui.opaqueFill(pal.surfaceAlt));
        rect.set(0, 0, w, h);
        canvas.drawRoundRect(rect, dp(14), dp(14), paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1f, dp(1)));
        paint.setColor(pal.border);
        canvas.drawRoundRect(rect, dp(14), dp(14), paint);

        TowerLayoutPolicy.Layout layout =
                TowerLayoutPolicy.layout(panels.size());
        switch (layout.tier) {
            case EMPTY: drawEmpty(canvas, w, h); break;
            case FLOORS: drawFloors(canvas, pad, w); break;
            default: drawGrid(canvas, pad, w, layout); break;
        }
    }

    private void drawEmpty(Canvas canvas, float w, float h) {
        paint.setStyle(Paint.Style.FILL);
        paint.setTypeface(Typeface.DEFAULT_BOLD);
        paint.setTextSize(dp(14));
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setColor(pal.accent);
        String cta = TextUtils.ellipsize(
                "Menara kosong — ＋ Tambah akun pertama",
                paint, w - dp(24), TextUtils.TruncateAt.END)
                .toString();
        drawCenteredText(canvas, cta, w / 2f, h / 2f);
        paint.setTypeface(Typeface.DEFAULT);
        paint.setTextAlign(Paint.Align.LEFT);
    }

    private void drawFloors(Canvas canvas, float pad, float w) {
        float rowH = dp(64);
        float avatarR = dp(22); // lingkaran 44dp
        int pulsingIndex = 0;
        for (int i = 0; i < panels.size(); i++) {
            HubPolicy.Panel p = panels.get(i);
            HubPolicy.Status status = p.status();
            boolean sleeping = status == HubPolicy.Status.SLEEPING;
            boolean unchecked =
                    status == HubPolicy.Status.ONLINE_UNCHECKED;
            float alpha = unchecked ? 0.5f
                    : isPulsing(p) ? pulseAlpha(pulsingIndex++) : 1f;
            float top = pad + i * rowH;
            float cy = top + rowH / 2f;
            float avatarCx = pad + dp(4) + avatarR;

            // Avatar lingkaran warna akun; tidur outline saja.
            if (sleeping) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(Math.max(1f, dp(1.5f)));
                paint.setColor(pal.muted);
                canvas.drawCircle(avatarCx, cy, avatarR, paint);
            } else {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(withAlphaFactor(
                        Ui.opaqueFill(p.color), alpha));
                canvas.drawCircle(avatarCx, cy, avatarR, paint);
            }
            paint.setStyle(Paint.Style.FILL);
            paint.setTypeface(Typeface.DEFAULT_BOLD);
            paint.setTextSize(dp(18));
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setColor(sleeping ? pal.muted
                    : withAlphaFactor(0xFFFFFFFF, alpha));
            drawCenteredText(canvas, initial(p), avatarCx, cy);

            // Nama + status teks.
            float textX = avatarCx + avatarR + dp(12);
            float lampCx = w - pad - dp(10);
            float textMaxW = Math.max(dp(24),
                    lampCx - dp(14) - textX);
            paint.setTextAlign(Paint.Align.LEFT);
            paint.setTextSize(dp(15));
            paint.setColor(sleeping ? pal.muted : pal.text);
            String name = TextUtils.ellipsize(
                    p.name.trim().isEmpty() ? "Akun" : p.name,
                    paint, textMaxW, TextUtils.TruncateAt.END)
                    .toString();
            canvas.drawText(name, textX, cy - dp(4), paint);
            paint.setTypeface(Typeface.DEFAULT);
            paint.setTextSize(dp(12));
            paint.setColor(sleeping || unchecked
                    ? pal.muted : lampColor(p));
            String statusLabel = TextUtils.ellipsize(statusText(p),
                    paint, textMaxW, TextUtils.TruncateAt.END)
                    .toString();
            canvas.drawText(statusLabel, textX, cy + dp(15), paint);

            drawLamp(canvas, lampCx, cy, dp(5), p, alpha);

            if (i + 1 < panels.size()) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(Math.max(1f, dp(1)));
                paint.setColor(pal.border);
                canvas.drawLine(textX, top + rowH, w - pad,
                        top + rowH, paint);
            }
            hitRects.add(new RectF(0, top, w, top + rowH));
            hitIds.add(p.id);
        }
    }

    private void drawGrid(Canvas canvas, float pad, float w,
                          TowerLayoutPolicy.Layout layout) {
        float cellW = (w - pad * 2) / layout.cols;
        float cellH = dp(layout.tier
                == TowerLayoutPolicy.Tier.GRID_2X2 ? 64
                : layout.tier == TowerLayoutPolicy.Tier.COLS_4
                ? 56 : 44);
        float winW = Math.min(cellW - dp(8), dp(48));
        float winH = Math.min(cellH - dp(14), dp(42));
        int pulsingIndex = 0;
        for (int i = 0; i < layout.visible; i++) {
            HubPolicy.Panel p = panels.get(i);
            HubPolicy.Status status = p.status();
            boolean sleeping = status == HubPolicy.Status.SLEEPING;
            boolean unchecked =
                    status == HubPolicy.Status.ONLINE_UNCHECKED;
            float alpha = unchecked ? 0.5f
                    : isPulsing(p) ? pulseAlpha(pulsingIndex++) : 1f;
            float cellLeft = pad + (i % layout.cols) * cellW;
            float cellTop = pad + (i / layout.cols) * cellH;
            float left = cellLeft + (cellW - winW) / 2f;
            float top = cellTop + (cellH - winH) / 2f;
            rect.set(left, top, left + winW, top + winH);

            // Jendela warna akun; tidur outline stroke saja.
            if (sleeping) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(Math.max(1f, dp(1.5f)));
                paint.setColor(pal.muted);
                canvas.drawRoundRect(rect, dp(8), dp(8), paint);
            } else {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(withAlphaFactor(
                        Ui.opaqueFill(p.color), alpha));
                canvas.drawRoundRect(rect, dp(8), dp(8), paint);
            }
            paint.setStyle(Paint.Style.FILL);
            paint.setTypeface(Typeface.DEFAULT_BOLD);
            paint.setTextSize(winH * 0.42f);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setColor(sleeping ? pal.muted
                    : withAlphaFactor(0xFFFFFFFF, alpha));
            drawCenteredText(canvas, initial(p),
                    left + winW / 2f, top + winH / 2f);
            paint.setTypeface(Typeface.DEFAULT);
            paint.setTextAlign(Paint.Align.LEFT);

            // Lampu di sudut jendela, bering permukaan menara.
            float lampR = Math.max(dp(3.5f), winH * 0.11f);
            float lampCx = left + winW - lampR * 0.4f;
            float lampCy = top + lampR * 0.4f;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Ui.opaqueFill(pal.surfaceAlt));
            canvas.drawCircle(lampCx, lampCy, lampR + dp(1.5f),
                    paint);
            drawLamp(canvas, lampCx, lampCy, lampR, p, alpha);

            hitRects.add(new RectF(cellLeft, cellTop,
                    cellLeft + cellW, cellTop + cellH));
            hitIds.add(p.id);
        }
        if (layout.overflow > 0) {
            paint.setStyle(Paint.Style.FILL);
            paint.setTextSize(dp(12));
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setColor(pal.muted);
            drawCenteredText(canvas,
                    "+" + layout.overflow + " akun lain",
                    w / 2f, pad + layout.rows * cellH + dp(12));
            paint.setTextAlign(Paint.Align.LEFT);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getAction() == MotionEvent.ACTION_DOWN) return true;
        if (e.getAction() == MotionEvent.ACTION_UP && listener != null) {
            for (int i = 0; i < hitRects.size(); i++) {
                if (hitRects.get(i).contains(e.getX(), e.getY())) {
                    performClick();
                    listener.onTap(hitIds.get(i));
                    return true;
                }
            }
        }
        return super.onTouchEvent(e);
    }

    @Override
    public boolean performClick() {
        super.performClick();
        return true;
    }
}

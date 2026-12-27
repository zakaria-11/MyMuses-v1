package id.jek.museng;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/** Menara mini satu custom view canvas (v1.1.0): jendela = akun,
 *  warna = status nyata dari HubPolicy, ketuk jendela membuka
 *  akun itu. Tanpa blur/thumbnail hidup. */
final class TowerMiniView extends View {
    interface OnWindowTap { void onTap(String accountId); }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private List<HubPolicy.Panel> panels = new ArrayList<>();
    private Ui.Palette pal;
    private OnWindowTap listener;
    private float pulse = 1f;
    private final List<RectF> hitRects = new ArrayList<>();
    private final List<String> hitIds = new ArrayList<>();

    TowerMiniView(Context ctx) {
        super(ctx);
        setClickable(true);
        setContentDescription("Menara akun, ketuk jendela untuk membuka akun");
    }

    void setData(List<HubPolicy.Panel> panels, Ui.Palette pal,
                 OnWindowTap listener) {
        this.panels = panels == null ? new ArrayList<>() : panels;
        this.pal = pal;
        this.listener = listener;
        requestLayout();
        invalidate();
    }

    void setPulse(float alpha) {
        pulse = Math.max(0.75f, Math.min(1f, alpha));
        invalidate();
    }

    private int cols() {
        int n = Math.max(1, panels.size());
        return Math.min(10, Math.max(4, (int) Math.ceil(Math.sqrt(n * 1.6))));
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        if (w <= 0) w = Ui.dp(getContext(), 320);
        int rows = Math.max(1,
                (int) Math.ceil(panels.size() / (float) cols()));
        int cell = Math.max(Ui.dp(getContext(), 18), w / cols());
        int h = rows * cell + Ui.dp(getContext(), 14);
        setMeasuredDimension(w, Math.min(h, Ui.dp(getContext(), 190)));
    }

    private int lampColor(HubPolicy.Panel p) {
        if (pal == null) return 0xFF888888;
        switch (p.status()) {
            case WORKING: case WARMING: return pal.lampWork;
            case NEEDS_LOGIN: case PENDING: return pal.lampLogin;
            case QUEUED: return pal.lampQueue;
            case ONLINE: return pal.lampOnline;
            case ONLINE_UNCHECKED: return pal.muted;
            default: return pal.muted;
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        hitRects.clear();
        hitIds.clear();
        if (pal == null) return;
        float pad = Ui.dp(getContext(), 8);
        float w = getWidth() - pad * 2;
        float h = getHeight() - pad * 2;
        // Badan menara.
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(pal.surfaceAlt);
        rect.set(pad, pad, pad + w, pad + h);
        canvas.drawRoundRect(rect, Ui.dp(getContext(), 14),
                Ui.dp(getContext(), 14), paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1f, Ui.dp(getContext(), 1)));
        paint.setColor(pal.border);
        canvas.drawRoundRect(rect, Ui.dp(getContext(), 14),
                Ui.dp(getContext(), 14), paint);
        if (panels.isEmpty()) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(pal.muted);
            paint.setTextSize(Ui.dp(getContext(), 13));
            paint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText("Menara kosong — tambah akun pertama",
                    getWidth() / 2f, getHeight() / 2f, paint);
            return;
        }
        int cols = cols();
        int rows = (int) Math.ceil(panels.size() / (float) cols);
        float cellW = w / cols;
        float cellH = h / Math.max(1, rows);
        float winW = Math.min(cellW * 0.62f, Ui.dp(getContext(), 34));
        float winH = Math.min(cellH * 0.62f, Ui.dp(getContext(), 26));
        for (int i = 0; i < panels.size(); i++) {
            HubPolicy.Panel p = panels.get(i);
            int cx = i % cols;
            int cy = i / cols;
            float left = pad + cx * cellW + (cellW - winW) / 2f;
            float top = pad + cy * cellH + (cellH - winH) / 2f;
            boolean pulsing = p.status() == HubPolicy.Status.WORKING
                    || p.status() == HubPolicy.Status.WARMING;
            paint.setStyle(Paint.Style.FILL);
            int color = lampColor(p);
            if (pulsing) {
                color = (Math.round(255 * pulse) << 24)
                        | (color & 0x00FFFFFF);
            }
            paint.setColor(color);
            rect.set(left, top, left + winW, top + winH);
            canvas.drawRoundRect(rect, Ui.dp(getContext(), 5),
                    Ui.dp(getContext(), 5), paint);
            hitRects.add(new RectF(left - cellW * 0.19f,
                    top - cellH * 0.19f,
                    left + winW + cellW * 0.19f,
                    top + winH + cellH * 0.19f));
            hitIds.add(p.id);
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

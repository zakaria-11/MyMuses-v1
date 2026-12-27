package id.jek.museng;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/** Ikon vektor digambar canvas: glyph teks mungil dilarang di
 *  chrome Web/panel. Target sentuh diatur pemanggil >=48dp,
 *  ikon visual 24dp di tengah. */
final class IconView extends View {
    enum Kind { HOME, BACK, FORWARD, REFRESH, PROMPT, MENU,
        CHEVRON_RIGHT, CLOSE, BROADCAST, TALK, WARM, SETTINGS,
        CHECK, BOLT }
    private final Kind kind;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    IconView(Context ctx, Kind kind, int color) {
        super(ctx);
        this.kind = kind;
        paint.setColor(color);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Ui.dp(ctx, 2));
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        setContentDescription(kind.name());
    }

    void setIconColor(int color) {
        paint.setColor(color);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        float w = getWidth(), h = getHeight();
        float s = Math.min(w, h) * 0.30f;
        float cx = w / 2f, cy = h / 2f;
        Path p = new Path();
        switch (kind) {
            case HOME:
                p.moveTo(cx - s, cy + s * 0.2f);
                p.lineTo(cx, cy - s);
                p.lineTo(cx + s, cy + s * 0.2f);
                p.moveTo(cx - s * 0.65f, cy - s * 0.1f);
                p.lineTo(cx - s * 0.65f, cy + s);
                p.lineTo(cx + s * 0.65f, cy + s);
                p.lineTo(cx + s * 0.65f, cy - s * 0.1f);
                break;
            case BACK:
                p.moveTo(cx + s * 0.5f, cy - s);
                p.lineTo(cx - s * 0.5f, cy);
                p.lineTo(cx + s * 0.5f, cy + s);
                break;
            case FORWARD:
            case CHEVRON_RIGHT:
                p.moveTo(cx - s * 0.5f, cy - s);
                p.lineTo(cx + s * 0.5f, cy);
                p.lineTo(cx - s * 0.5f, cy + s);
                break;
            case REFRESH:
                c.drawArc(cx - s, cy - s, cx + s, cy + s,
                        -60, 300, false, paint);
                p.moveTo(cx + s * 0.55f, cy - s * 1.05f);
                p.lineTo(cx + s * 0.95f, cy - s * 0.55f);
                p.lineTo(cx + s * 0.35f, cy - s * 0.45f);
                break;
            case PROMPT:
                p.moveTo(cx - s, cy + s);
                p.lineTo(cx - s * 0.55f, cy - s * 0.55f);
                p.lineTo(cx + s * 0.55f, cy - s);
                p.lineTo(cx + s, cy - s * 0.55f);
                p.lineTo(cx - s * 0.1f, cy + s * 0.75f);
                p.close();
                break;
            case MENU:
                paint.setStyle(Paint.Style.FILL);
                for (int i = -1; i <= 1; i++) {
                    c.drawCircle(cx, cy + i * s * 0.75f,
                            Ui.dp(getContext(), 2), paint);
                }
                paint.setStyle(Paint.Style.STROKE);
                return;
            case CLOSE:
                p.moveTo(cx - s * 0.7f, cy - s * 0.7f);
                p.lineTo(cx + s * 0.7f, cy + s * 0.7f);
                p.moveTo(cx + s * 0.7f, cy - s * 0.7f);
                p.lineTo(cx - s * 0.7f, cy + s * 0.7f);
                break;
            case BROADCAST:
                p.moveTo(cx - s, cy - s * 0.35f);
                p.lineTo(cx + s * 0.4f, cy - s);
                p.lineTo(cx + s * 0.4f, cy + s);
                p.lineTo(cx - s, cy + s * 0.35f);
                p.close();
                c.drawArc(cx + s * 0.55f, cy - s * 0.55f,
                        cx + s * 1.25f, cy + s * 0.55f,
                        -55, 110, false, paint);
                break;
            case TALK:
                c.drawRoundRect(cx - s, cy - s * 0.8f, cx + s,
                        cy + s * 0.55f, s * 0.35f, s * 0.35f, paint);
                p.moveTo(cx - s * 0.4f, cy + s * 0.55f);
                p.lineTo(cx - s * 0.4f, cy + s);
                p.lineTo(cx + s * 0.25f, cy + s * 0.55f);
                break;
            case WARM:
                p.moveTo(cx, cy - s);
                p.cubicTo(cx + s, cy - s * 0.1f, cx + s * 0.75f,
                        cy + s, cx, cy + s);
                p.cubicTo(cx - s * 0.75f, cy + s, cx - s,
                        cy - s * 0.1f, cx, cy - s);
                break;
            case SETTINGS:
                c.drawCircle(cx, cy, s * 0.42f, paint);
                for (int i = 0; i < 8; i++) {
                    double a = i * Math.PI / 4;
                    c.drawLine(cx + (float) Math.cos(a) * s * 0.62f,
                            cy + (float) Math.sin(a) * s * 0.62f,
                            cx + (float) Math.cos(a) * s,
                            cy + (float) Math.sin(a) * s, paint);
                }
                return;
            case CHECK:
                p.moveTo(cx - s, cy);
                p.lineTo(cx - s * 0.25f, cy + s * 0.75f);
                p.lineTo(cx + s, cy - s * 0.75f);
                break;
            case BOLT:
                p.moveTo(cx + s * 0.25f, cy - s);
                p.lineTo(cx - s * 0.55f, cy + s * 0.15f);
                p.lineTo(cx, cy + s * 0.15f);
                p.lineTo(cx - s * 0.25f, cy + s);
                p.lineTo(cx + s * 0.55f, cy - s * 0.15f);
                p.lineTo(cx, cy - s * 0.15f);
                p.close();
                break;
        }
        c.drawPath(p, paint);
    }
}

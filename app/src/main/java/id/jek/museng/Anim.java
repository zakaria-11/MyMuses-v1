package id.jek.museng;

import android.animation.ValueAnimator;
import android.view.View;
import android.view.animation.PathInterpolator;

import java.util.ArrayList;
import java.util.List;

/** Satu-satunya animator hidup (v1.1.0), instance per pemilik
 *  (MainActivity / FloatingService), bukan static. Hanya
 *  alpha/translasi/scale/rotation; nol padding/height/elevation/
 *  blur; nol sentuh root/bottomNav/rail/webHost/WebView/wallpaper/
 *  insets. Tanpa Overshoot/Bounce. */
final class Anim {
    static final PathInterpolator EASE =
            new PathInterpolator(0.2f, 0f, 0f, 1f);

    private boolean enabled;
    private final List<View> pulseRegistry = new ArrayList<>();
    private ValueAnimator heartbeat;
    private String enteredScreen;
    private int generation;

    Anim(boolean reduceAnimations, float durationScale) {
        enabled = MotionPolicy.animEnabled(reduceAnimations,
                durationScale);
    }

    boolean enabled() { return enabled; }

    /** Reduce live: toggle langsung berlaku, animator berhenti. */
    void setEnabled(boolean reduceAnimations, float durationScale) {
        enabled = MotionPolicy.animEnabled(reduceAnimations,
                durationScale);
        if (!enabled) pauseAll();
    }

    private final java.util.List<ValueAnimator> tracked =
            new ArrayList<>();

    static float durationScale(android.content.Context ctx) {
        try {
            return android.provider.Settings.Global.getFloat(
                    ctx.getContentResolver(),
                    android.provider.Settings.Global
                            .ANIMATOR_DURATION_SCALE, 1f);
        } catch (Throwable t) {
            return 1f;
        }
    }

    private void guardDetach(final View v) {
        v.addOnAttachStateChangeListener(
                new View.OnAttachStateChangeListener() {
                    @Override
                    public void onViewAttachedToWindow(View view) { }
                    @Override
                    public void onViewDetachedFromWindow(View view) {
                        view.animate().cancel();
                        view.setAlpha(1f);
                        view.setTranslationX(0f);
                        view.setTranslationY(0f);
                        view.setScaleX(1f);
                        view.setScaleY(1f);
                        pulseRegistry.remove(view);
                        stopHeartbeatIfEmpty();
                    }
                });
    }

    /** Entrance layar hanya ganti layar sungguhan. */
    boolean enterScreen(View v, String screen, int direction) {
        if (v == null) return false;
        boolean enter = enabled && MotionPolicy.shouldEnter(
                enteredScreen, screen, false, 1f);
        enteredScreen = screen;
        generation++;
        if (!enter) {
            v.setAlpha(1f);
            v.setTranslationX(0f);
            return false;
        }
        guardDetach(v);
        final int gen = generation;
        v.animate().cancel();
        // Anti-dobel v1.1.5: jangan alpha 0 di atas root/wallpaper;
        // translasi 12dp + alpha min .92 saja.
        v.setAlpha(1f);
        v.setTranslationX(0f);
        v.animate().translationX(0f)
                .setDuration(MotionPolicy.BASE_MS)
                .setInterpolator(EASE)
                .withEndAction(() -> {
                    if (gen == generation) {
                        v.setAlpha(1f); v.setTranslationX(0f);
                    }
                }).start();
        return true;
    }

    int generation() { return generation; }

    /** Entrance kartu stagger maks 8; holder recycle di-reset
     *  dulu supaya tidak blank. */
    void animateIn(View v, int position) {
        if (v == null) return;
        v.animate().cancel();
        v.setAlpha(1f);
        v.setTranslationY(0f);
        if (!enabled || position >= MotionPolicy.STAGGER_MAX) return;
        guardDetach(v);
        v.setAlpha(1f);
        v.setTranslationY(0f);
        v.animate().translationY(0f)
                .setDuration(MotionPolicy.ENTRANCE_MS)
                .setStartDelay(MotionPolicy.staggerDelayMs(
                        position, false))
                .setInterpolator(EASE).start();
    }

    void pop(View v) {
        if (v == null || !enabled) return;
        guardDetach(v);
        v.setScaleX(0.6f);
        v.setScaleY(0.6f);
        v.animate().scaleX(1f).scaleY(1f)
                .setDuration(MotionPolicy.FAST_MS)
                .setInterpolator(EASE).start();
    }

    void panelIn(View v) {
        if (v == null) return;
        if (!enabled) {
            v.setAlpha(1f); v.setScaleX(1f); v.setScaleY(1f);
            return;
        }
        guardDetach(v);
        v.setAlpha(1f);
        v.setScaleX(1f);
        v.setScaleY(1f);
        v.animate().scaleX(1f).scaleY(1f)
                .setDuration(MotionPolicy.BASE_MS)
                .setInterpolator(EASE).start();
    }

    /** Slide+fade dock 220ms; reduce = snap nilai akhir. */
    void slideFade(View v, float fromX) {
        if (v == null) return;
        v.animate().cancel();
        if (!enabled) {
            v.setAlpha(1f); v.setTranslationX(0f);
            return;
        }
        guardDetach(v);
        v.setAlpha(1f);
        v.setTranslationX(0f);
        v.animate().translationX(0f)
                .setDuration(220).setInterpolator(EASE).start();
    }

    /** Slide+fade keluar dock; reduce = nilai akhir seketika. */
    void slideFadeOut(View v, float toX, Runnable end) {
        if (v == null) { if (end != null) end.run(); return; }
        v.animate().cancel();
        if (!enabled) {
            v.setAlpha(1f); v.setTranslationX(0f);
            if (end != null) end.run();
            return;
        }
        guardDetach(v);
        v.animate().translationX(0f)
                .setDuration(220).setInterpolator(EASE)
                .withEndAction(() -> {
                    v.setAlpha(1f); v.setTranslationX(0f);
                    if (end != null) end.run();
                }).start();
    }

    void stop(View v) {
        if (v == null) return;
        v.animate().cancel(); v.setAlpha(1f); v.setTranslationX(0f);
    }
    /** Sheet muncul sekali halus lalu diam; alpha tetap 1. */
    void sheetIn(View v, float fromX) {
        if (v == null) return;
        v.animate().cancel();
        v.setAlpha(1f);
        if (!enabled) { v.setTranslationX(0f); return; }
        guardDetach(v);
        v.setTranslationX(fromX);
        v.animate().translationX(0f).setDuration(180)
                .setInterpolator(EASE).start();
    }

    /** Fade gelembung Web; reduce = snap nilai akhir. */
    void fadeTo(View v, float alpha) {
        if (v == null) return;
        v.animate().cancel();
        if (!enabled) { v.setAlpha(alpha); return; }
        guardDetach(v);
        v.animate().alpha(alpha).setDuration(180)
                .setInterpolator(EASE).start();
    }

    private ValueAnimator wiggle;
    /** Wiggle dek sentuh: rotasi/translasi kecil siklus 220ms,
     *  cap 2,5 dtk; reduce = border+tick saja di pemanggil. */
    void wiggleStart(final View v) {
        wiggleStop(v);
        if (v == null || !enabled) return;
        guardDetach(v);
        final long start = android.os.SystemClock.uptimeMillis();
        wiggle = ValueAnimator.ofFloat(0f, 1f);
        wiggle.setDuration(DeckPolicy.WIGGLE_CYCLE_MS);
        wiggle.setRepeatCount(ValueAnimator.INFINITE);
        wiggle.addUpdateListener(a -> {
            long elapsed = android.os.SystemClock.uptimeMillis() - start;
            if (!DeckPolicy.wiggleActive(true, false,
                    v.isAttachedToWindow(), false, false, elapsed)) {
                wiggleStop(v); return;
            }
            v.setRotation(DeckPolicy.rotationAt(elapsed));
            v.setTranslationX(Ui.dp(v.getContext(),
                    DeckPolicy.translationAt(elapsed)));
        });
        tracked.add(wiggle);
        wiggle.start();
    }
    void wiggleStop(View v) {
        if (wiggle != null) { wiggle.cancel(); tracked.remove(wiggle); wiggle = null; }
        if (v != null) { v.setRotation(0f); v.setTranslationX(0f); }
    }

    void shake(View v) {
        if (v == null || !enabled) return;
        guardDetach(v);
        v.animate().cancel();
        float d = Ui.dp(v.getContext(), 8);
        v.animate().translationX(d).setDuration(60)
                .withEndAction(() -> v.animate().translationX(-d)
                        .setDuration(90).withEndAction(() ->
                                v.animate().translationX(0f)
                                        .setDuration(70).start())
                        .start())
                .start();
    }

    void liftTo(View dot, float targetY) {
        if (dot == null) return;
        if (!enabled) {
            dot.setTranslationY(targetY);
            return;
        }
        guardDetach(dot);
        dot.animate().translationY(targetY)
                .setDuration(MotionPolicy.LIFT_MS)
                .setInterpolator(EASE).start();
    }

    /** Count-up nilai berubah saja, tidak dari 0. */
    void countUp(final android.widget.TextView v, int from, int to,
                 final String prefix, final String suffix) {
        if (v == null) return;
        if (!enabled || from == to) {
            v.setText(prefix + to + suffix);
            return;
        }
        guardDetach(v);
        ValueAnimator a = ValueAnimator.ofInt(from, to);
        a.setDuration(MotionPolicy.COUNT_MS);
        a.setInterpolator(EASE);
        a.addUpdateListener(anim -> v.setText(
                prefix + anim.getAnimatedValue() + suffix));
        tracked.add(a);
        a.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(
                    android.animation.Animator animation) {
                tracked.remove(a);
            }
        });
        a.start();
    }

    /** Registry pulse maks 10, satu heartbeat 1600ms reverse. */
    void registerPulse(View v) {
        if (v == null || !enabled) return;
        if (pulseRegistry.contains(v)
                || pulseRegistry.size()
                        >= MotionPolicy.PULSE_REGISTRY_MAX) return;
        guardDetach(v);
        pulseRegistry.add(v);
        startHeartbeat();
    }

    private void startHeartbeat() {
        if (heartbeat != null || pulseRegistry.isEmpty()) return;
        heartbeat = ValueAnimator.ofFloat(0f, 1f);
        heartbeat.setDuration(MotionPolicy.PULSE_MS);
        heartbeat.setRepeatCount(ValueAnimator.INFINITE);
        heartbeat.setRepeatMode(ValueAnimator.REVERSE);
        heartbeat.setInterpolator(EASE);
        heartbeat.addUpdateListener(anim -> {
            float scale = 0.82f + 0.18f
                    * (Float) anim.getAnimatedValue();
            for (View v : new ArrayList<>(pulseRegistry)) {
                v.setAlpha(1f);
                v.setScaleX(scale); v.setScaleY(scale);
            }
        });
        heartbeat.start();
    }

    private void stopHeartbeatIfEmpty() {
        if (pulseRegistry.isEmpty() && heartbeat != null) {
            heartbeat.cancel();
            heartbeat = null;
        }
    }

    /** Pause/cancel total: latar, keyboard, reduce, PIN. */
    void pauseAll() {
        for (ValueAnimator a : new ArrayList<>(tracked)) a.cancel();
        tracked.clear();
        if (heartbeat != null) {
            heartbeat.cancel();
            heartbeat = null;
        }
        for (View v : pulseRegistry) { v.setAlpha(1f); v.setScaleX(1f); v.setScaleY(1f); }
        pulseRegistry.clear();
    }
}

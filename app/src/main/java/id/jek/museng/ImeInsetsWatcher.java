package id.jek.museng;

import android.content.res.Configuration;
import android.view.View;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsAnimationCompat;
import androidx.core.view.WindowInsetsCompat;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * SATU helper insets untuk MainActivity dan FloatingService
 * (v4.3.4, diperketat v4.4.0). API query insets maksimum IME
 * dibuang total dari seluruh kode: crash IllegalArgumentException
 * di OEM saat keyboard dibuka (HP v4.3.3). Target tinggi
 * keyboard dari upperBound WindowInsetsAnimationCompat.onStart
 * + cache per ukuran window + koreksi settle getInsets biasa
 * 160ms dengan ambang kecil 2dp.
 *
 * Anti-flicker: layout hanya berubah saat target berubah,
 * nilai animasi per frame tidak diterapkan, emit hanya bila
 * nilai benar berubah. Animasi tumpang tindih dijaga
 * generation counter. Semua pemanggilan getInsets/isVisible/
 * listener insets hanya di file ini, dikunci
 * tests/check-regressions.py.
 */
public final class ImeInsetsWatcher {

    public interface Listener {
        /** bars = systemBars+cutout; imeTargetPx = target akhir. */
        void onInsets(Insets bars, int imeTargetPx);
    }

    private final View view;
    private final Listener listener;
    private final int settleThresholdPx;
    private final Map<String, Integer> cacheByWindow =
            new HashMap<>();
    private final Map<WindowInsetsAnimationCompat, Integer>
            animationGenerations = new IdentityHashMap<>();
    private int targetPx;
    private int lastVisiblePx;
    private boolean imeVisible;
    private int generation;
    private Insets lastBars = Insets.NONE;
    private Insets lastEmittedBars;
    private int lastEmittedTargetPx;
    private boolean emittedOnce;
    private Runnable settleRunnable;

    private ImeInsetsWatcher(View view, Listener listener) {
        this.view = view;
        this.listener = listener;
        this.settleThresholdPx = ImePolicy.settleThresholdPx(
                view.getResources().getDisplayMetrics().density);
    }

    public static ImeInsetsWatcher attach(View view,
                                          Listener listener) {
        ImeInsetsWatcher watcher = new ImeInsetsWatcher(view, listener);
        watcher.install();
        return watcher;
    }

    private String cacheKey() {
        boolean landscape = view.getResources().getConfiguration()
                .orientation == Configuration.ORIENTATION_LANDSCAPE;
        int w = view.getWidth();
        int h = view.getHeight();
        if (w <= 0 || h <= 0) {
            w = view.getResources().getDisplayMetrics().widthPixels;
            h = view.getResources().getDisplayMetrics().heightPixels;
        }
        return ImePolicy.cacheKey(landscape, w, h,
                view.getResources().getDisplayMetrics().density);
    }

    private int cachedPx() {
        Integer v = cacheByWindow.get(cacheKey());
        return v == null ? 0 : v;
    }

    private void updateCache(int observedPx) {
        String key = cacheKey();
        Integer old = cacheByWindow.get(key);
        cacheByWindow.put(key, ImePolicy.cacheUpdate(
                old == null ? 0 : old, observedPx));
    }

    private boolean animating() {
        return !animationGenerations.isEmpty();
    }

    /** Emit hanya bila bars/target benar berubah (anti churn). */
    private void emitIfChanged() {
        boolean barsChanged = lastEmittedBars == null
                || !lastEmittedBars.equals(lastBars);
        if (!ImePolicy.shouldEmit(lastEmittedTargetPx, targetPx,
                barsChanged, !emittedOnce)) {
            return;
        }
        emittedOnce = true;
        lastEmittedBars = lastBars;
        lastEmittedTargetPx = targetPx;
        listener.onInsets(lastBars, targetPx);
    }

    private void setTarget(int next) {
        targetPx = next;
        emitIfChanged();
    }

    private void scheduleSettle() {
        cancelSettle();
        final int gen = generation;
        settleRunnable = () -> {
            settleRunnable = null;
            if (!imeVisible) return;
            if (animating()) return;
            if (!ImePolicy.isCurrentGeneration(gen, generation)
                    && generation > 0) {
                return;
            }
            updateCache(lastVisiblePx);
            setTarget(ImePolicy.settleCorrection(
                    targetPx, lastVisiblePx, settleThresholdPx));
        };
        view.postDelayed(settleRunnable, ImePolicy.SETTLE_MS);
    }

    private void cancelSettle() {
        if (settleRunnable != null) {
            view.removeCallbacks(settleRunnable);
            settleRunnable = null;
        }
    }

    private void install() {
        ViewCompat.setWindowInsetsAnimationCallback(view,
                new WindowInsetsAnimationCompat.Callback(
                        WindowInsetsAnimationCompat.Callback
                                .DISPATCH_MODE_CONTINUE_ON_SUBTREE) {
                    @Override
                    public WindowInsetsAnimationCompat.BoundsCompat
                            onStart(
                            WindowInsetsAnimationCompat animation,
                            WindowInsetsAnimationCompat.BoundsCompat
                                    bounds) {
                        if ((animation.getTypeMask()
                                & WindowInsetsCompat.Type.ime()) != 0) {
                            int gen = ++generation;
                            animationGenerations.put(animation, gen);
                            int target = ImePolicy.animationTarget(
                                    bounds.getUpperBound().bottom,
                                    cachedPx());
                            updateCache(target);
                            if (target > 0) setTarget(target);
                        }
                        return bounds;
                    }

                    @Override
                    public WindowInsetsCompat onProgress(
                            WindowInsetsCompat insets,
                            java.util.List<WindowInsetsAnimationCompat>
                                    running) {
                        // Nilai per frame sengaja tidak diterapkan:
                        // target upperBound yang dipakai.
                        return insets;
                    }

                    @Override
                    public void onEnd(
                            WindowInsetsAnimationCompat animation) {
                        if ((animation.getTypeMask()
                                & WindowInsetsCompat.Type.ime()) != 0) {
                            Integer gen = animationGenerations
                                    .remove(animation);
                            // Callback animasi lama tidak menimpa
                            // yang baru: settle hanya dari generasi
                            // terkini dan saat tidak ada animasi lain.
                            if (gen != null
                                    && ImePolicy.isCurrentGeneration(
                                            gen, generation)
                                    && !animating() && imeVisible) {
                                scheduleSettle();
                            }
                        }
                    }
                });
        ViewCompat.setOnApplyWindowInsetsListener(view,
                (v, insets) -> {
                    lastBars = insets.getInsets(
                            WindowInsetsCompat.Type.systemBars()
                                    | WindowInsetsCompat.Type
                                            .displayCutout());
                    imeVisible = insets.isVisible(
                            WindowInsetsCompat.Type.ime());
                    lastVisiblePx = insets.getInsets(
                            WindowInsetsCompat.Type.ime()).bottom;
                    if (!imeVisible) {
                        cancelSettle();
                        animationGenerations.clear();
                        setTarget(0);
                        // Root sudah mem-padding: insets dikonsumsi
                        // agar WebView/halaman tidak menghitung
                        // nav+IME dobel (scroll nyangkut v1.1.1).
                        return WindowInsetsCompat.CONSUMED;
                    }
                    int target = ImePolicy.applyTarget(true,
                            lastVisiblePx, cachedPx(), targetPx);
                    targetPx = target;
                    emitIfChanged();
                    if (!animating()) scheduleSettle();
                    return WindowInsetsCompat.CONSUMED;
                });
        ViewCompat.requestApplyInsets(view);
    }

    public void detach() {
        cancelSettle();
        animationGenerations.clear();
        ViewCompat.setOnApplyWindowInsetsListener(view, null);
        ViewCompat.setWindowInsetsAnimationCallback(view, null);
    }
}

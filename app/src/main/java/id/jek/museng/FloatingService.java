package id.jek.museng;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.IBinder;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import android.content.Context;
import android.content.res.ColorStateList;
import android.view.ContextThemeWrapper;

import androidx.core.view.ViewCompat;
import androidx.core.widget.NestedScrollView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;

/**
 * Floating chat session: a draggable bubble over other apps.
 * Tap to open a small panel: switch account, send a quick prompt,
 * toggle automation for the selected account.
 */
public class FloatingService extends Service {

    public static final String ACTION_STOP = "id.jek.museng.FLOATING_STOP";
    static volatile boolean running;

    private WindowManager wm;
    private View bubble;
    private View panel;
    private WindowManager.LayoutParams bubbleParams;
    private WindowManager.LayoutParams panelParams;
    private Store store;
    private Ui.Palette pal;
    private String selectedAccountId;
    private boolean approveConfirmArmed;
    private long approveConfirmAt;
    // Konfirmasi dua ketuk mematikan guard dari panel overlay
    // (dialog activity tidak bisa tampil dari service).
    private long guardConfirmAt;
    // Tombol otomasi ringkas panel untuk update label in-place
    // tanpa rebuild panel (draf prompt cepat selamat, v4.3.3).
    private final java.util.Map<String, MaterialButton>
            quickButtons = new java.util.HashMap<>();
    // Tinggi keyboard terakhir dari insets panel; panel di-clamp
    // di atasnya dan di atas bottom nav (bug HP v4.3.1).
    private int panelImeBottom;
    // Draf prompt cepat selamat tutup-buka panel + rotasi (Fase 1).
    private String panelPromptDraft = "";
    private TextInputEditText panelPromptInput;
    private Anim anim;
    private ImeInsetsWatcher panelImeWatcher;
    private int panelMaxHeightPx;
    private boolean panelAutomationExpanded;
    private final android.os.Handler handler =
            new android.os.Handler(android.os.Looper.getMainLooper());
    // While the panel is open, re-check the PIN grace period so the
    // panel closes itself the moment it expires (S1).
    private final Runnable pinWatch = new Runnable() {
        @Override
        public void run() {
            if (panel == null) return;
            if (store != null && store.pinCurrentlyLocked()) {
                closePanel();
                Toast.makeText(FloatingService.this,
                        "Panel terkunci lagi (PIN kedaluwarsa)",
                        Toast.LENGTH_SHORT).show();
                return;
            }
            handler.postDelayed(this, 5000);
        }
    };

    private void closePanel() {
        if (anim != null) anim.pauseAll();
        if (panelImeWatcher != null) {
            panelImeWatcher.detach();
            panelImeWatcher = null;
        }
        // Konfirmasi dua ketuk guard tidak bocor ke panel
        // berikutnya (v4.3.3).
        guardConfirmAt = 0;
        handler.removeCallbacks(pinWatch);
        // Referensi hanya dilepas bila window benar-benar terlepas;
        // bila removeView gagal, panel lama tetap tercatat supaya
        // toggle berikutnya mencoba melepasnya lagi, bukan menumpuk
        // window panel baru di atasnya (v4.1.1).
        if (removeView(panel)) panel = null;
    }

    /** Every panel action re-checks the PIN lock (S1): opening the
     *  panel while unlocked must not grant actions after expiry. */
    private boolean guardPanelAction() {
        store = new Store(this);
        if (store.pinCurrentlyLocked()) {
            closePanel();
            Toast.makeText(this, "My Muses terkunci — buka aplikasi "
                    + "dan masukkan PIN dulu", Toast.LENGTH_SHORT).show();
            return false;
        }
        return true;
    }

    private int attentionCount() {
        int n = 0;
        for (Store.Account a : store.accounts) {
            if (store.runtimePendingApproval(a.id)
                    || "logged_out".equals(a.authState)
                    || "needs_auth".equals(store.runtimeStatus(a.id))) {
                n++;
            }
        }
        return n;
    }

    /** Bubble avatar akun aktif cincin identitas + badge perhatian. */
    private View buildBubbleView() {
        Store.Account a = store.byId(selectedAccountId);
        if (a == null) a = store.byId(store.lastAccountId());
        FrameLayout wrap = new FrameLayout(this);
        TextView b = new TextView(this);
        String letter = a != null && !a.name.trim().isEmpty()
                ? a.name.trim().substring(0, 1).toUpperCase() : "⚡";
        b.setText(letter);
        b.setTextSize(22);
        b.setTypeface(android.graphics.Typeface.DEFAULT,
                android.graphics.Typeface.BOLD);
        b.setTextColor(0xFFFFFFFF);
        b.setGravity(Gravity.CENTER);
        android.graphics.drawable.GradientDrawable bg =
                new android.graphics.drawable.GradientDrawable();
        bg.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        bg.setColor(Ui.opaqueFill(a != null ? a.color : pal.accent));
        bg.setStroke(Math.max(2, Ui.dp(this, 3)),
                a != null ? a.color : pal.accent);
        b.setBackground(bg);
        b.setElevation(Ui.dp(this, 8));
        int size = Ui.dp(this, 44);
        FrameLayout.LayoutParams blp =
                new FrameLayout.LayoutParams(size, size);
        blp.gravity = Gravity.CENTER;
        b.setLayoutParams(blp);
        wrap.addView(b);
        // Jendela bundar berlampu: titik status akun terpilih.
        String bot = a != null ? store.runtimeStatus(a.id) : "";
        boolean needsLogin = a != null
                && ("logged_out".equals(a.authState)
                        || "needs_auth".equals(bot));
        int lamp = needsLogin ? pal.lampLogin
                : "working".equals(bot) ? pal.lampWork
                : store.runtimePendingApproval(
                        a != null ? a.id : "") ? pal.lampLogin
                : a != null && store.runtimeLoaded(a.id)
                        && "authenticated".equals(a.authState)
                        ? pal.lampOnline : pal.muted;
        View lampDot = Ui.statusDot(this, lamp, 12);
        FrameLayout.LayoutParams lampLp =
                new FrameLayout.LayoutParams(Ui.dp(this, 12),
                        Ui.dp(this, 12));
        lampLp.gravity = Gravity.BOTTOM | Gravity.END;
        lampDot.setLayoutParams(lampLp);
        wrap.addView(lampDot);
        if (anim != null && a != null
                && ("working".equals(bot)
                        || store.runtimePendingApproval(a.id))) {
            anim.registerPulse(lampDot);
        }
        int attention = attentionCount();
        if (attention > 0) {
            TextView badge = new TextView(this);
            badge.setText(String.valueOf(attention));
            badge.setTextSize(11);
            badge.setTypeface(android.graphics.Typeface.DEFAULT,
                    android.graphics.Typeface.BOLD);
            badge.setTextColor(0xFFFFFFFF);
            badge.setGravity(Gravity.CENTER);
            badge.setBackground(Ui.circle(pal.lampLogin));
            int bs = Ui.dp(this, 22);
            FrameLayout.LayoutParams badgeLp =
                    new FrameLayout.LayoutParams(bs, bs);
            badgeLp.gravity = Gravity.TOP | Gravity.END;
            badge.setLayoutParams(badgeLp);
            wrap.addView(badge);
            if (anim != null) anim.pop(badge);
        }
        wrap.setFilterTouchesWhenObscured(true);
        wrap.setOnTouchListener(new DragListener());
        return wrap;
    }

    private int screenWidth() {
        return getResources().getDisplayMetrics().widthPixels;
    }

    private int screenHeight() {
        return getResources().getDisplayMetrics().heightPixels;
    }

    private void clampBubble() {
        int size = Ui.dp(this, PanelLayoutPolicy.BUBBLE_SIZE_DP);
        bubbleParams.x = PanelLayoutPolicy.clampBubbleX(
                bubbleParams.x, size, screenWidth());
        // Cadangan bottom nav sama seperti panel: bubble tidak
        // menutupi nav (v4.3.3).
        bubbleParams.y = PanelLayoutPolicy.clampY(
                bubbleParams.y, size, screenHeight(),
                panelNavReserve(), panelImeBottom);
    }

    /** Rotasi/perubahan ukuran layar: clamp ulang bubble dan
     *  panel ke layar baru, posisi tidak keluar/tertutup. */
    @Override
    public void onConfigurationChanged(
            android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        try {
            if (bubble != null && bubbleParams != null && wm != null) {
                clampBubble();
                wm.updateViewLayout(bubble, bubbleParams);
                if (store != null) {
                    store.setBubblePos(bubbleParams.x, bubbleParams.y);
                }
            }
            if (panel != null && panelParams != null) {
                relayoutPanel();
                if (store != null) {
                    store.setPanelPos(panelParams.x, panelParams.y);
                }
            }
        } catch (Throwable t) {
            CrashLog.record(this,
                    "FloatingService.onConfigurationChanged", t);
        }
    }

    /** Cadangan bawah panel: bottom nav aplikasi (~80dp) + margin,
     *  supaya panel tidak menutupi nav Setelan walau melayang di
     *  atas aplikasi sendiri. */
    private int panelNavReserve() { return Ui.dp(this, 96); }

    private void clampPanel(int widthDp, int heightPx) {
        panelParams.x = PanelLayoutPolicy.clampX(
                panelParams.x, Ui.dp(this, widthDp), screenWidth());
        panelParams.y = PanelLayoutPolicy.clampY(panelParams.y,
                heightPx, screenHeight(), panelNavReserve(),
                panelImeBottom);
    }

    /** Hitung ulang tinggi maksimum + posisi panel dari insets
     *  keyboard terakhir, lalu terapkan ke window. */
    private void relayoutPanel() {
        if (panel == null || panelParams == null || wm == null) return;
        panelMaxHeightPx = PanelLayoutPolicy.maxPanelHeight(
                screenHeight(), Ui.dp(this, 24), panelNavReserve(),
                panelImeBottom, Ui.dp(this, 560), Ui.dp(this, 240));
        int h = panel.getHeight() > 0
                ? Math.min(panel.getHeight(), panelMaxHeightPx)
                : panelMaxHeightPx;
        clampPanel(PanelLayoutPolicy.panelWidthDp(panelParams.width,
                getResources().getDisplayMetrics().density), h);
        try { wm.updateViewLayout(panel, panelParams); }
        catch (Throwable ignored) { }
        panel.requestLayout();
    }

    /** Insets IME panel: keyboard terbuka -> panel menyusut dan
     *  naik di atas keyboard, tidak tertutup di belakangnya. */
    private void watchPanelInsets(View v) {
        if (panelImeWatcher != null) panelImeWatcher.detach();
        panelImeWatcher = ImeInsetsWatcher.attach(v, (bars, ime) -> {
            if (PanelLayoutPolicy.imeTargetChanged(panelImeBottom, ime)) {
                panelImeBottom = ime;
                v.post(this::relayoutPanel);
            }
        });
    }

    /** Seret panel dari judulnya ke posisi aman; posisi tersimpan
     *  dan selalu di-clamp di atas nav/keyboard. */
    private void makePanelDraggable(View handle, int widthDp) {
        handle.setOnTouchListener(new View.OnTouchListener() {
            private int startX, startY;
            private float touchX, touchY;
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (panel == null || panelParams == null) return false;
                switch (event.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        startX = panelParams.x;
                        startY = panelParams.y;
                        touchX = event.getRawX();
                        touchY = event.getRawY();
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        panelParams.x = startX
                                + (int) (event.getRawX() - touchX);
                        panelParams.y = startY
                                + (int) (event.getRawY() - touchY);
                        int h = panel.getHeight() > 0
                                ? panel.getHeight() : panelMaxHeightPx;
                        clampPanel(widthDp, h);
                        try { wm.updateViewLayout(panel, panelParams); }
                        catch (Throwable ignored) { }
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (store != null) {
                            store.setPanelPos(panelParams.x, panelParams.y);
                        }
                        return true;
                    default:
                        return false;
                }
            }
        });
    }

    @Override
    public void onCreate() {
        super.onCreate();
        CrashLog.install(this);
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        // v4.0.3: dibungkus menyeluruh. Service ini bisa di-restart
        // sistem (START_STICKY) tanpa activity; exception di sini
        // (Store/palette/bubble) tidak boleh membunuh proses, dan
        // startForeground harus dicoba pertama supaya tidak kena
        // ForegroundServiceDidNotStartInTime.
        try {
            if (intent != null && ACTION_STOP.equals(intent.getAction())) {
                try { stopForeground(true); } catch (Throwable ignored) { }
                stopSelf();
                return START_NOT_STICKY;
            }
            if (bubble == null) {
                if (!startForegroundNotification()) {
                    stopSelf();
                    return START_NOT_STICKY;
                }
                store = new Store(this);
                pal = new Ui.Palette(store.themePreset(), 100);
                selectedAccountId = store.lastAccountId();
                running = true;
                showBubble();
            }
            return START_STICKY;
        } catch (Throwable t) {
            CrashLog.record(this, "FloatingService.onStartCommand", t);
            try { stopSelf(); } catch (Throwable ignored) { }
            return START_NOT_STICKY;
        }
    }

    @Override
    public void onDestroy() {
        running = false;
        try {
            handler.removeCallbacksAndMessages(null);
            if (removeView(panel)) panel = null;
            if (removeView(bubble)) bubble = null;
        } catch (Throwable ignored) { }
        super.onDestroy();
    }

    /** true bila view tidak lagi terpasang di WindowManager. */
    private boolean removeView(View v) {
        if (v == null) return true;
        if (wm == null) return false;
        try {
            wm.removeView(v);
            return true;
        } catch (Throwable t) {
            CrashLog.record(this, "FloatingService.removeView", t);
            return false;
        }
    }

    /** false bila startForeground gagal total: pemanggil stopSelf
     *  agar sistem tidak membunuh proses (FGS tidak pernah start). */
    private boolean startForegroundNotification() {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) {
                nm.createNotificationChannel(new NotificationChannel(
                        "museng_floating", "Sesi mengambang",
                        NotificationManager.IMPORTANCE_LOW));
            }
            Intent open = new Intent(this, MainActivity.class);
            PendingIntent pi = PendingIntent.getActivity(this, 7, open,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Notification notification = new Notification.Builder(this, "museng_floating")
                    .setSmallIcon(android.R.drawable.stat_notify_chat)
                    .setContentTitle("My Muses mengambang")
                    .setContentText("Ketuk bubble untuk pindah akun / kirim prompt")
                    .setContentIntent(pi)
                    .build();
            if (Build.VERSION.SDK_INT >= 34) {
                try {
                    startForeground(42, notification,
                            android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
                    return true;
                } catch (Throwable t) {
                    // OEM menolak tipe FGS: coba tanpa tipe di bawah.
                }
            }
            startForeground(42, notification);
            return true;
        } catch (Throwable t) {
            CrashLog.record(this, "FloatingService.startForeground", t);
            return false;
        }
    }

    private int overlayType() {
        return Build.VERSION.SDK_INT >= 26
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
    }

    private void showBubble() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Izin tampil di atas aplikasi lain belum diberikan",
                    Toast.LENGTH_LONG).show();
            stopSelf();
            return;
        }
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        int size = Ui.dp(this, PanelLayoutPolicy.BUBBLE_SIZE_DP);
        bubbleParams = new WindowManager.LayoutParams(
                size, size, overlayType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT);
        bubbleParams.gravity = Gravity.TOP | Gravity.START;
        bubbleParams.x = store.bubbleX() >= 0
                ? store.bubbleX() : Ui.dp(this, 16);
        bubbleParams.y = store.bubbleY() >= 0
                ? store.bubbleY() : Ui.dp(this, 220);
        clampBubble();
        bubble = buildBubbleView();
        try {
            wm.addView(bubble, bubbleParams);
        } catch (Throwable t) {
            bubble = null;
            Toast.makeText(this, "Bubble gagal ditampilkan",
                    Toast.LENGTH_SHORT).show();
            stopSelf();
        }
    }

    private final class DragListener implements View.OnTouchListener {
        private int startX, startY;
        private float touchX, touchY;
        private boolean moved;
        private long downAt;

        @Override
        public boolean onTouch(View v, MotionEvent event) {
            switch (event.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    startX = bubbleParams.x;
                    startY = bubbleParams.y;
                    touchX = event.getRawX();
                    touchY = event.getRawY();
                    moved = false;
                    downAt = System.currentTimeMillis();
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    int dx = (int) (event.getRawX() - touchX);
                    int dy = (int) (event.getRawY() - touchY);
                    if (Math.abs(dx) > 12 || Math.abs(dy) > 12) moved = true;
                    if (moved) {
                        bubbleParams.x = startX + dx;
                        bubbleParams.y = startY + dy;
                        clampBubble();
                        try {
                            wm.updateViewLayout(bubble, bubbleParams);
                        } catch (Throwable ignored) { }
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP:
                    if (moved) {
                        bubbleParams.x = PanelLayoutPolicy.snapBubbleX(
                                bubbleParams.x,
                                Ui.dp(FloatingService.this,
                                        PanelLayoutPolicy.BUBBLE_SIZE_DP),
                                screenWidth());
                        clampBubble();
                        try {
                            wm.updateViewLayout(bubble, bubbleParams);
                        } catch (Throwable ignored) { }
                        if (store != null) {
                            store.setBubblePos(bubbleParams.x,
                                    bubbleParams.y);
                        }
                    }
                    if (!moved) {
                        if (System.currentTimeMillis() - downAt > 550) {
                            // Long-press: menu bubble.
                            panelAction("home", false);
                            Toast.makeText(FloatingService.this,
                                    "Membuka HUB My Muses",
                                    Toast.LENGTH_SHORT).show();
                        } else {
                            togglePanel();
                        }
                    }
                    return true;
                default:
                    return false;
            }
        }
    }

    private void togglePanel() {
        if (panel != null) {
            closePanel();
            return;
        }
        store = new Store(this); // fresh accounts/status
        anim = new Anim(store.reduceAnimations(),
                Anim.durationScale(this));
        pal = new Ui.Palette(store.themePreset(), 100);

        // M2: the bubble honours the same PIN lock as the app. While
        // locked it shows no account names and cannot toggle automation.
        if (store.pinCurrentlyLocked()) {
            LinearLayout lockedCol = Ui.column(this);
            lockedCol.setBackground(Ui.rounded(pal.surface, pal.border, 18, this));
            lockedCol.setPadding(Ui.dp(this, 16), Ui.dp(this, 14),
                    Ui.dp(this, 16), Ui.dp(this, 14));
            lockedCol.setElevation(Ui.dp(this, 10));
            TextView lockedTitle = Ui.text(this, "My Muses terkunci ⠿", 16, pal.text, true);
            lockedCol.addView(lockedTitle);
            TextView lockedSub = Ui.text(this,
                    "Buka aplikasi dan masukkan PIN dulu untuk memakai panel ini.",
                    13, pal.muted, false);
            lockedSub.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 12));
            lockedCol.addView(lockedSub);
            MaterialButton openApp = smallButton("Buka aplikasi");
            openApp.setOnClickListener(v -> {
                Intent intent = new Intent(this, MainActivity.class);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                startActivity(intent);
                togglePanel();
            });
            lockedCol.addView(openApp);
            panel = lockedCol;
            lockedCol.setFilterTouchesWhenObscured(true);
            lockedCol.setOnTouchListener((v, event) -> {
                if (event.getAction() == MotionEvent.ACTION_OUTSIDE) {
                    closePanel();
                    return true;
                }
                return false;
            });
            panelParams = new WindowManager.LayoutParams(
                    Ui.dp(this, 300), WindowManager.LayoutParams.WRAP_CONTENT,
                    overlayType(),
                    WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                            | (store.secureScreen()
                                    ? WindowManager.LayoutParams.FLAG_SECURE : 0),
                    PixelFormat.TRANSLUCENT);
            panelParams.gravity = Gravity.TOP | Gravity.START;
            panelParams.softInputMode =
                    WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE;
            panelParams.x = store.panelX() >= 0 ? store.panelX()
                    : bubbleParams.x - Ui.dp(this, 40);
            panelParams.y = store.panelY() >= 0 ? store.panelY()
                    : bubbleParams.y + Ui.dp(this, 64);
            panelImeBottom = 0;
            clampPanel(300, Ui.dp(this, 200));
            makePanelDraggable(lockedTitle, 300);
            watchPanelInsets(lockedCol);
            try {
                wm.addView(panel, panelParams);
                panel.post(this::relayoutPanel);
            } catch (Throwable t) {
                panel = null;
            }
            return;
        }
        if (selectedAccountId == null || store.byId(selectedAccountId) == null) {
            selectedAccountId = store.lastAccountId();
        }

        LinearLayout col = Ui.column(this);
        col.setBackground(Ui.rounded(pal.surface, pal.border, 18, this));
        col.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
        col.setElevation(Ui.dp(this, 10));
        // Tepi tumpukan kartu lantai offset 6/12dp (statis).
        for (int edge : new int[]{12, 6}) {
            View stackEdge = new View(this);
            stackEdge.setBackground(Ui.rounded(pal.surfaceAlt,
                    pal.border, 6, this));
            LinearLayout.LayoutParams elp = Ui.matchWrap();
            elp.height = Ui.dp(this, 4);
            elp.leftMargin = Ui.dp(this, edge);
            elp.rightMargin = Ui.dp(this, edge);
            elp.bottomMargin = Ui.dp(this, 3);
            stackEdge.setLayoutParams(elp);
            col.addView(stackEdge);
        }

        LinearLayout header = Ui.row(this);
        header.setMinimumHeight(Ui.dp(this, 48));
        Store.Account sel = store.byId(selectedAccountId);
        if (sel == null) sel = store.byId(store.lastAccountId());
        if (sel != null) header.addView(Ui.avatar(this, sel.name,
                sel.color, 36));
        String selStatus = sel == null ? "Belum ada akun"
                : "working".equals(store.runtimeStatus(sel.id))
                        ? "Sedang bekerja"
                        : "logged_out".equals(sel.authState)
                                || "needs_auth".equals(
                                        store.runtimeStatus(sel.id))
                                        ? "Perlu login" : "Siap";
        TextView panelTitle = Ui.text(this,
                (sel != null ? sel.name : "My Muses")
                        + " · " + selStatus, 15, pal.text, true);
        panelTitle.setPadding(Ui.dp(this, 8), 0, 0, 0);
        header.addView(panelTitle, Ui.weight());
        IconView close = new IconView(this, IconView.Kind.CLOSE,
                pal.muted);
        close.setLayoutParams(new LinearLayout.LayoutParams(
                Ui.dp(this, 48), Ui.dp(this, 48)));
        close.setContentDescription("Tutup panel");
        close.setOnClickListener(v -> togglePanel());
        header.addView(close);
        col.addView(header);
        col.addView(panelSummary());
        col.addView(accountBubbles());
        col.addView(approveAllButton());
        col.addView(actionGrid());
        col.addView(automationQuick());

        TextInputEditText prompt = new TextInputEditText(themed());
        panelPromptInput = prompt;
        prompt.setText(panelPromptDraft);
        prompt.setSelection(prompt.getText().length());
        prompt.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a,
                                          int b, int c) { }
            public void onTextChanged(CharSequence s, int a,
                                      int b, int c) { }
            public void afterTextChanged(android.text.Editable s) {
                panelPromptDraft = s.toString();
            }
        });
        prompt.setHint("Prompt cepat untuk akun terpilih…");
        prompt.setHintTextColor(pal.muted);
        prompt.setTextColor(pal.text);
        prompt.setBackground(Ui.rounded(pal.surfaceAlt, pal.border, 10, this));
        prompt.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8));
        prompt.setMinLines(1);
        LinearLayout.LayoutParams plp = Ui.matchWrap();
        plp.topMargin = Ui.dp(this, 10);
        prompt.setLayoutParams(plp);
        col.addView(prompt);

        LinearLayout actions = Ui.row(this);
        actions.setPadding(0, Ui.dp(this, 10), 0, 0);
        MaterialButton send = smallButton("Isi ke akun");
        send.setOnClickListener(v -> {
            if (!guardPanelAction()) return;
            String text = prompt.getText().toString().trim();
            if (text.isEmpty() || selectedAccountId == null) {
                Toast.makeText(this, "Pilih akun dan isi prompt dulu",
                        Toast.LENGTH_SHORT).show();
                return;
            }
            panelPromptDraft = "";
            openAccount(selectedAccountId, text);
        });
        actions.addView(send, Ui.weight());
        MaterialButton auto = smallButton(autoLabel());
        auto.setOnClickListener(v -> {
            if (!guardPanelAction()) return;
            // Reload right before saving so a toggle here cannot
            // overwrite changes MainActivity made meanwhile (H2).
            store = new Store(this);
            Store.Account a = store.byId(selectedAccountId);
            if (a == null) return;
            boolean anyOn = a.autoApprove
                    || !"off".equals(a.autoChoiceMode)
                    || a.autoContinue || a.autoRetry;
            if (anyOn) {
                // Honest OFF: every automation stops, including
                // continue/retry. An aggressive choice mode is
                // switched off explicitly, never silently rewritten
                // to safe while claiming ON (M16).
                a.autoApprove = false;
                a.autoChoiceMode = "off";
                a.autoContinue = false;
                a.autoRetry = false;
                store.saveAccounts();
                auto.setText(autoLabel());
                Toast.makeText(this, "Semua otomasi " + a.name
                        + " mati (izin, pilihan, lanjut, retry)",
                        Toast.LENGTH_SHORT).show();
            } else {
                a.autoApprove = true;
                a.autoChoiceMode = "safe";
                // autoContinue/autoRetry stay off; the label says
                // "sebagian" so ON never overclaims.
                store.saveAccounts();
                auto.setText(autoLabel());
                Toast.makeText(this, "Otomasi " + a.name
                        + " aktif sebagian: izin + pilihan aman. "
                        + "Lanjut/retry tetap mati.",
                        Toast.LENGTH_SHORT).show();
            }
        });
        actions.addView(auto, Ui.weight());
        col.addView(actions);

        panelImeBottom = 0;
        panelMaxHeightPx = PanelLayoutPolicy.maxPanelHeight(
                screenHeight(), Ui.dp(this, 24), panelNavReserve(), 0,
                PanelLayoutPolicy.panelCapPx(screenHeight()),
                Ui.dp(this, 240));
        NestedScrollView scroll = new NestedScrollView(this) {
            @Override
            protected void onMeasure(int widthSpec, int heightSpec) {
                int capped = MeasureSpec.makeMeasureSpec(
                        panelMaxHeightPx, MeasureSpec.AT_MOST);
                super.onMeasure(widthSpec, capped);
            }
        };
        scroll.setBackgroundColor(Ui.opaqueFill(pal.surface));
        scroll.setClipChildren(true); scroll.setClipToPadding(true);
        col.setBackgroundColor(Ui.opaqueFill(pal.surface));
        scroll.addView(col);
        scroll.setFilterTouchesWhenObscured(true);
        scroll.setOnTouchListener((v, event) -> {
            if (event.getAction() == MotionEvent.ACTION_OUTSIDE) {
                closePanel();
                return true;
            }
            return false;
        });
        panel = scroll;
        panelParams = new WindowManager.LayoutParams(
                Ui.dp(this, 320),
                WindowManager.LayoutParams.WRAP_CONTENT,
                overlayType(),
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | (store.secureScreen()
                                ? WindowManager.LayoutParams.FLAG_SECURE : 0),
                PixelFormat.TRANSLUCENT);
        panelParams.gravity = Gravity.TOP | Gravity.START;
        // Keyboard prompt cepat: window menyusut (adjustResize) dan
        // insets IME menggeser panel ke atas keyboard.
        panelParams.softInputMode =
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE;
        panelParams.x = store.panelX() >= 0 ? store.panelX()
                : bubbleParams.x - Ui.dp(this, 40);
        panelParams.y = store.panelY() >= 0 ? store.panelY()
                : bubbleParams.y + Ui.dp(this, 64);
        clampPanel(320, panelMaxHeightPx);
        makePanelDraggable(panelTitle, 320);
        watchPanelInsets(scroll);
        try {
            wm.addView(panel, panelParams);
            if (anim != null) anim.panelIn(panel);
            panel.post(this::relayoutPanel);
            handler.removeCallbacks(pinWatch);
            handler.postDelayed(pinWatch, 5000);
        } catch (Throwable t) {
            panel = null;
            Toast.makeText(this, "Panel mengambang gagal dibuka", Toast.LENGTH_SHORT).show();
        }
    }


    /** Gelembung akun baris avatar horizontal: ketuk pindah,
     *  tekan lama pilih untuk prompt cepat. Bukan baris Buka. */
    private View accountBubbles() {
        LinearLayout row = Ui.row(this);
        row.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 2));
        if (store.accounts.isEmpty()) {
            row.addView(Ui.text(this,
                    "Belum ada akun. Tambah dulu di aplikasi.",
                    13, pal.muted, false));
            return row;
        }
        for (Store.Account a : store.accounts) {
            boolean selected = a.id.equals(selectedAccountId);
            FrameLayout cell = new FrameLayout(this);
            cell.setMinimumWidth(Ui.dp(this, 56));
            cell.setMinimumHeight(Ui.dp(this, 64));
            cell.setContentDescription("Pindah ke akun " + a.name);
            TextView av = Ui.avatar(this, a.name, a.color,
                    selected ? 46 : 42);
            FrameLayout.LayoutParams alp = new FrameLayout.LayoutParams(
                    Ui.dp(this, selected ? 46 : 42),
                    Ui.dp(this, selected ? 46 : 42));
            alp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
            av.setLayoutParams(alp);
            cell.addView(av);
            String bot = store.runtimeStatus(a.id);
            boolean needs = "needs_auth".equals(bot)
                    || "logged_out".equals(a.authState);
            int lamp = needs
                    || store.runtimePendingApproval(a.id)
                            ? pal.lampLogin
                    : "working".equals(bot) ? pal.lampWork
                    : store.runtimeLoaded(a.id)
                            ? pal.lampOnline : pal.muted;
            View dot = Ui.statusDot(this, lamp, 10);
            FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(
                    Ui.dp(this, 10), Ui.dp(this, 10));
            dlp.gravity = Gravity.TOP | Gravity.END;
            dlp.topMargin = Ui.dp(this, 34);
            dlp.rightMargin = Ui.dp(this, 6);
            dot.setLayoutParams(dlp);
            cell.addView(dot);
            TextView nm = Ui.text(this, a.name, 10,
                    selected ? pal.text : pal.muted, selected);
            nm.setGravity(Gravity.CENTER);
            nm.setSingleLine(true);
            nm.setEllipsize(android.text.TextUtils.TruncateAt.END);
            FrameLayout.LayoutParams nlp = new FrameLayout.LayoutParams(
                    Ui.dp(this, 56), Ui.dp(this, 16));
            nlp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
            nm.setLayoutParams(nlp);
            cell.addView(nm);
            cell.setOnClickListener(v -> {
                if (!guardPanelAction()) return;
                selectedAccountId = a.id;
                openAccount(a.id, null);
            });
            cell.setOnLongClickListener(v -> {
                if (!guardPanelAction()) return true;
                selectedAccountId = a.id;
                Toast.makeText(this,
                        "Akun terpilih untuk prompt cepat: " + a.name,
                        Toast.LENGTH_SHORT).show();
                return true;
            });
            row.addView(cell);
        }
        android.widget.HorizontalScrollView scroll =
                new android.widget.HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setBackgroundColor(Ui.opaqueFill(pal.surface));
        scroll.setClipChildren(true); scroll.setClipToPadding(true);
        scroll.addView(row);
        return scroll;
    }

    /** Ringkasan data nyata saja: tidak ada persen token palsu. */
    private View panelSummary() {
        LinearLayout col = Ui.column(this);
        col.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 2));
        Store.Account a = store.byId(selectedAccountId);
        if (a == null) a = store.byId(store.lastAccountId());
        String name = a != null ? a.name : "Belum ada akun";
        String status = a == null ? ""
                : "working".equals(store.runtimeStatus(a.id))
                        ? "Sedang bekerja"
                        : "logged_out".equals(a.authState)
                                || "needs_auth".equals(store.runtimeStatus(a.id))
                                        ? "Perlu login"
                                        : "authenticated".equals(a.authState)
                                                ? "Sudah login" : "Siap";
        // Cap efektif runtime dari MainActivity (adaptif RAM);
        // preset pengguna tidak diubah, clamp ditampilkan jujur.
        int effectiveCap = store.runtimeEffectiveCap(
                store.maxWarmTabs());
        col.addView(Ui.text(this,
                "Akun " + store.accounts.size()
                        + " · Sesi aktif " + store.runtimePoolSize()
                        + "/" + effectiveCap
                        + (effectiveCap < store.maxWarmTabs()
                                ? " (preset " + store.maxWarmTabs()
                                        + ", efektif " + effectiveCap
                                        + " karena RAM)" : "")
                        + " · Izin menunggu " + store.runtimePendingCount(),
                12, pal.muted, false));
        String sweep = store.approveAllStatus();
        if (!sweep.isEmpty()) {
            TextView st = Ui.text(this, sweep, 12, pal.accent, false);
            st.setPadding(0, Ui.dp(this, 4), 0, 0);
            col.addView(st);
        }
        return col;
    }

    private View approveAllButton() {
        LinearLayout col = Ui.column(this);
        col.setPadding(0, Ui.dp(this, 8), 0, 0);
        if (store.approveAllRunning()) {
            MaterialButton stop = smallButton("■ Stop setujui semua izin");
            stop.setTextColor(pal.danger);
            stop.setOnClickListener(v -> {
                if (!guardPanelAction()) return;
                panelAction("approve_all_stop", false);
                togglePanel();
                togglePanel();
            });
            col.addView(stop, Ui.matchWrap());
            return col;
        }
        int pending = store.runtimePendingCount();
        MaterialButton big = smallButton(approveConfirmArmed
                ? "Ketuk lagi: setujui izin di " + store.accounts.size()
                        + " akun"
                : "✓ Setujui semua izin"
                        + (pending > 0 ? " (" + pending + " menunggu)" : ""));
        big.setTextColor(pal.onAccent);
        big.setBackgroundTintList(
                android.content.res.ColorStateList.valueOf(Ui.opaqueFill(pal.accent)));
        big.setTextSize(15);
        big.setOnClickListener(v -> {
            if (!guardPanelAction()) return;
            long now = System.currentTimeMillis();
            if (!approveConfirmArmed || now - approveConfirmAt > 6000) {
                approveConfirmArmed = true;
                approveConfirmAt = now;
                Toast.makeText(this,
                        "Memeriksa " + store.accounts.size()
                                + " akun satu per satu di latar. "
                                + "Kartu sensitif dilewati. Ketuk lagi "
                                + "untuk jalan.",
                        Toast.LENGTH_LONG).show();
                togglePanel();
                togglePanel();
                return;
            }
            approveConfirmArmed = false;
            panelAction("approve_all", true);
        });
        col.addView(big, Ui.matchWrap());
        return col;
    }

    private void panelAction(String action, boolean closeAfter) {
        Intent intent = new Intent(this, MainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        intent.putExtra("panelAction", action);
        InternalIntentAuth.stamp(this, intent);
        startActivity(intent);
        if (closeAfter) closePanel();
    }

    private View actionGrid() {
        LinearLayout col = Ui.column(this);
        Object[][] actions = {
                {IconView.Kind.REFRESH, "Muat ulang", "reload"},
                {IconView.Kind.HOME, "Beranda", "home"},
                {IconView.Kind.BROADCAST, "Broadcast", "broadcast"},
                {IconView.Kind.TALK, "Muse Talk", "team"},
                {IconView.Kind.WARM, "Panaskan", "warmup"},
                {IconView.Kind.SETTINGS, "Pengaturan", "settings"},
        };
        for (int i = 0; i < actions.length; i += 3) {
            LinearLayout row = Ui.row(this);
            row.setPadding(0, Ui.dp(this, 6), 0, 0);
            for (int j = i; j < Math.min(i + 3, actions.length); j++) {
                final String action = (String) actions[j][2];
                String label = (String) actions[j][1];
                LinearLayout cell = Ui.column(this);
                cell.setGravity(Gravity.CENTER);
                cell.setMinimumHeight(Ui.dp(this, 56));
                cell.setContentDescription(label);
                cell.setBackground(Ui.ripple(pal.surfaceAlt,
                        pal.border, 12, this,
                        (0x33 << 24) | (pal.accent & 0x00FFFFFF)));
                IconView icon = new IconView(this,
                        (IconView.Kind) actions[j][0], pal.text);
                icon.setLayoutParams(new LinearLayout.LayoutParams(
                        Ui.dp(this, 24), Ui.dp(this, 24)));
                cell.addView(icon);
                TextView t = Ui.text(this, label, 10, pal.text, false);
                t.setGravity(Gravity.CENTER);
                cell.addView(t);
                cell.setOnClickListener(v -> {
                    if (!guardPanelAction()) return;
                    boolean background = "reload".equals(action)
                            || "warmup".equals(action);
                    panelAction(action, !background);
                    if (background) {
                        togglePanel();
                        togglePanel();
                    }
                });
                LinearLayout.LayoutParams lp = Ui.weight();
                if (j > i) lp.leftMargin = Ui.dp(this, 6);
                cell.setLayoutParams(lp);
                row.addView(cell);
            }
            col.addView(row);
        }
        return col;
    }

    // Otomasi ringkas semua akun: field Store yang sama dengan
    // pengaturan per akun, state jujur ON/sebagian/OFF.
    private String quickState(String key) {
        store = new Store(this);
        if (store.accounts.isEmpty()) return "OFF";
        int n = 0;
        for (Store.Account a : store.accounts) {
            boolean on;
            switch (key) {
                case "approve": on = a.autoApprove; break;
                case "choice": on = !"off".equals(a.autoChoiceMode); break;
                case "continue": on = a.autoContinue; break;
                case "retry": on = a.autoRetry; break;
                case "guard": on = a.guardSensitive; break;
                case "webperm": on = "muse".equals(a.webPermissionMode); break;
                default: on = false; break;
            }
            if (on) n++;
        }
        if (n == 0) return "OFF";
        return n == store.accounts.size() ? "ON" : "sebagian";
    }

    private void toggleAll(String key) {
        store = new Store(this);
        if (store.accounts.isEmpty()) return;
        boolean turnOn = !"ON".equals(quickState(key));
        for (Store.Account a : store.accounts) {
            switch (key) {
                case "approve": a.autoApprove = turnOn; break;
                case "choice": a.autoChoiceMode = turnOn ? "safe" : "off"; break;
                case "continue": a.autoContinue = turnOn; break;
                case "retry": a.autoRetry = turnOn; break;
                case "guard": a.guardSensitive = turnOn; break;
                case "webperm":
                    a.webPermissionMode = turnOn ? "muse" : "ask";
                    break;
                default: break;
            }
        }
        store.saveAccounts();
        Toast.makeText(this, "Otomasi " + key + " "
                + (turnOn ? "aktif" : "mati") + " untuk semua "
                + store.accounts.size() + " akun"
                + ("guard".equals(key) && !turnOn
                        ? ". Hati-hati: guard sensitif mati." : "."),
                Toast.LENGTH_LONG).show();
    }

    /** Label+warna satu tombol otomasi ringkas, in-place. */
    private void refreshQuickButton(String key, String label) {
        MaterialButton b = quickButtons.get(key);
        if (b == null) return;
        String state = quickState(key);
        boolean guardWarn = "guard".equals(key)
                && PanelLayoutPolicy.guardWarning(state);
        boolean guardArmed = "guard".equals(key)
                && PanelLayoutPolicy.twoTapValid(guardConfirmAt,
                        System.currentTimeMillis(), 6000);
        b.setText(guardArmed
                ? "⚠ Ketuk lagi: matikan guard"
                : (guardWarn ? "⚠ " : "") + label + ": " + state);
        b.setTextColor(guardWarn || guardArmed ? pal.warn : pal.text);
        b.setStrokeColor(ColorStateList.valueOf(
                guardWarn || guardArmed ? pal.warn : pal.border));
    }

    private View automationQuick() {
        quickButtons.clear();
        LinearLayout col = Ui.column(this);
        // Ringkas default: 1 baris ringkasan, ketuk buka detail.
        LinearLayout summaryRow = Ui.row(this);
        summaryRow.setMinimumHeight(Ui.dp(this, 48));
        summaryRow.setPadding(0, Ui.dp(this, 8), 0, 0);
        String guardState = quickState("guard");
        TextView summary = Ui.text(this,
                "Otomasi ringkas · approve " + quickState("approve")
                        + " · guard " + guardState
                        + (PanelLayoutPolicy.guardWarning(guardState)
                                ? " ⚠" : ""),
                13, PanelLayoutPolicy.guardWarning(guardState)
                        ? pal.warn : pal.text, true);
        summaryRow.addView(summary, Ui.weight());
        summaryRow.addView(Ui.text(this,
                panelAutomationExpanded ? "Tutup ›" : "Detail ›",
                13, pal.accent, true));
        summaryRow.setOnClickListener(v -> {
            panelAutomationExpanded = !panelAutomationExpanded;
            togglePanel();
            togglePanel();
        });
        col.addView(summaryRow);
        if (!panelAutomationExpanded) return col;
        String[][] rows = {
                {"approve", "Auto-approve"},
                {"choice", "Auto-choice"},
                {"continue", "Auto-lanjut"},
                {"retry", "Auto-retry"},
                {"guard", "Guard sensitif"},
                {"webperm", "Izin browser"},
        };
        for (int i = 0; i < rows.length; i += 2) {
            LinearLayout row = Ui.row(this);
            row.setPadding(0, Ui.dp(this, 6), 0, 0);
            for (int j = i; j < Math.min(i + 2, rows.length); j++) {
                final String key = rows[j][0];
                final String label = rows[j][1];
                MaterialButton b = smallButton(label);
                quickButtons.put(key, b);
                refreshQuickButton(key, label);
                b.setOnClickListener(v -> {
                    if (!guardPanelAction()) return;
                    boolean turnOn = !"ON".equals(quickState(key));
                    if (PanelLayoutPolicy.guardNeedsConfirm(key, turnOn)
                            && !PanelLayoutPolicy.twoTapValid(
                                    guardConfirmAt,
                                    System.currentTimeMillis(), 6000)) {
                        guardConfirmAt = System.currentTimeMillis();
                        Toast.makeText(this,
                                "Guard sensitif mati = otomasi bisa "
                                        + "menyetujui pembayaran, hapus "
                                        + "permanen, kata sandi, dan kode "
                                        + "verifikasi tanpa dilewati. "
                                        + "Ketuk lagi untuk mematikan.",
                                Toast.LENGTH_LONG).show();
                        // In-place: panel tidak dibangun ulang,
                        // draf prompt cepat tidak hilang.
                        refreshQuickButton(key, label);
                        return;
                    }
                    guardConfirmAt = 0;
                    toggleAll(key);
                    refreshQuickButton(key, label);
                });
                if (j > i) {
                    LinearLayout.LayoutParams lp = Ui.weight();
                    lp.leftMargin = Ui.dp(this, 8);
                    b.setLayoutParams(lp);
                    row.addView(b);
                } else {
                    row.addView(b, Ui.weight());
                }
            }
            col.addView(row);
        }
        MaterialButton stop = smallButton("Matikan bubble");
        stop.setOnClickListener(v -> stopSelf());
        LinearLayout.LayoutParams slp = Ui.matchWrap();
        slp.topMargin = Ui.dp(this, 8);
        stop.setLayoutParams(slp);
        col.addView(stop);
        return col;
    }

    private String autoLabel() {
        Store.Account a = store == null ? null
                : store.byId(selectedAccountId);
        if (a == null) return "⚡ Auto OFF";
        boolean anyOn = a.autoApprove || !"off".equals(a.autoChoiceMode)
                || a.autoContinue || a.autoRetry;
        boolean allOn = a.autoApprove && !"off".equals(a.autoChoiceMode)
                && a.autoContinue && a.autoRetry;
        if (allOn) return "⚡ Auto ON";
        return anyOn ? "⚡ Auto sebagian" : "⚡ Auto OFF";
    }

    /** Panel hidup di window overlay: widget Material butuh
     *  konteks bertema aplikasi, bukan konteks Service polos. */
    private Context themed() {
        return new ContextThemeWrapper(this, R.style.AppTheme);
    }

    private MaterialButton smallButton(String label) {
        MaterialButton b = new MaterialButton(themed());
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(13);
        b.setTextColor(pal.text);
        b.setBackgroundTintList(ColorStateList.valueOf(Ui.opaqueFill(pal.surfaceAlt)));
        b.setStrokeColor(ColorStateList.valueOf(pal.border));
        b.setStrokeWidth(Math.max(1, Ui.dp(this, 1)));
        b.setCornerRadius(Ui.dp(this, 10));
        b.setMinHeight(Ui.dp(this, 48));
        b.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 6));
        return b;
    }

    private void openAccount(String accountId, String fillText) {
        Intent intent = new Intent(this, MainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        intent.putExtra("openAccountId", accountId);
        if (fillText != null) intent.putExtra("fillText", fillText);
        InternalIntentAuth.stamp(this, intent);
        startActivity(intent);
        closePanel();
    }
}

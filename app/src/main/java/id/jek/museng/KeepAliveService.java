package id.jek.museng;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;

/**
 * Optional "keep alive" foreground service. Android/OEM battery savers
 * kill background processes aggressively (especially on low-RAM phones);
 * a visible foreground service makes the process much harder to kill so
 * warm account tabs and running Muse sessions survive in the background.
 * It does no polling and holds no wake lock: cost is just the notification.
 *
 * v4.0.3: seluruh onStartCommand dibungkus dan startForeground dicoba
 * paling pertama dengan notifikasi minimal. Service yang dimulai lewat
 * startForegroundService wajib memanggil startForeground dalam ~5 detik;
 * bila itu gagal / dilempar, service langsung stopSelf supaya tidak
 * memicu ForegroundServiceDidNotStartInTimeException yang membunuh
 * seluruh proses (kandidat FC async setelah startup).
 */
public class KeepAliveService extends Service {

    public static final String ACTION_STOP = "id.jek.museng.KEEPALIVE_STOP";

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
        try {
            if (intent != null && ACTION_STOP.equals(intent.getAction())) {
                try { stopForeground(true); } catch (Throwable ignored) { }
                stopSelf();
                return START_NOT_STICKY;
            }
            if (!startForegroundMinimal()) {
                // Gagal jadi foreground: berhenti sendiri daripada
                // membiarkan sistem membunuh proses karena FGS yang
                // tidak pernah start.
                stopSelf();
                return START_NOT_STICKY;
            }
            return START_STICKY;
        } catch (Throwable t) {
            CrashLog.record(this, "KeepAliveService.onStartCommand", t);
            try { stopSelf(); } catch (Throwable ignored) { }
            return START_NOT_STICKY;
        }
    }

    /** startForeground secepat mungkin; false bila semua cara gagal. */
    private boolean startForegroundMinimal() {
        try {
            NotificationManager nm = (NotificationManager)
                    getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) {
                nm.createNotificationChannel(new NotificationChannel(
                        "museng_keepalive", "Jaga tetap hidup",
                        NotificationManager.IMPORTANCE_LOW));
            }
            Intent open = new Intent(this, MainActivity.class);
            PendingIntent pi = PendingIntent.getActivity(this, 9, open,
                    PendingIntent.FLAG_UPDATE_CURRENT
                            | PendingIntent.FLAG_IMMUTABLE);
            Notification notification =
                    new Notification.Builder(this, "museng_keepalive")
                            .setSmallIcon(android.R.drawable.stat_notify_sync)
                            .setContentTitle("My Muses menjaga sesi tetap hidup")
                            .setContentText("Tab akun dan otomasi tetap jalan di latar")
                            .setContentIntent(pi)
                            .setOngoing(true)
                            .build();
            if (Build.VERSION.SDK_INT >= 34) {
                try {
                    startForeground(43, notification,
                            android.content.pm.ServiceInfo
                                    .FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
                    return true;
                } catch (Throwable t) {
                    // OEM menolak tipe FGS: coba tanpa tipe di bawah.
                }
            }
            startForeground(43, notification);
            return true;
        } catch (Throwable t) {
            CrashLog.record(this, "KeepAliveService.startForeground", t);
            return false;
        }
    }
}

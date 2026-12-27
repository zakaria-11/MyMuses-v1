package id.jek.museng;

import android.content.Context;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Crash handler bertingkat (v4.0.3).
 *
 * v4.0.2 masih force-close di HP tanpa jejak yang bisa dibaca pengguna.
 * Kelas ini hanya memakai API Android polos (tanpa AppCompat/Material)
 * supaya jalur pencatatannya sendiri tidak ikut crash:
 *
 * 1. {@link #install(Context)} dipasang sedini mungkin
 *    (MainActivity.attachBaseContext, juga onCreate kedua service).
 *    Uncaught exception di thread mana pun ditulis sinkron ke file
 *    internal {@code last_crash.txt}, lalu diteruskan ke handler
 *    bawaan sistem (proses tetap mati seperti biasa, tidak ditelan).
 * 2. Pada launch berikutnya MainActivity membaca file itu dan
 *    menampilkan layar error polos berisi stack trace yang bisa
 *    disalin, alih-alih langsung menjalankan startup yang sama dan
 *    FC buta lagi. File hanya dihapus saat pengguna menekan
 *    "Coba lagi" / "Bersihkan data tampilan".
 * 3. Kegagalan yang tertangkap try/catch di onCreate/render juga
 *    ditulis lewat {@link #record(Context, String, Throwable)} agar
 *    jejaknya sama.
 */
public final class CrashLog {

    private static final String FILE_NAME = "last_crash.txt";
    private static final int MAX_BYTES = 64 * 1024;
    private static volatile boolean installed;

    private CrashLog() { }

    /** Pasang handler global sekali per proses. Aman dipanggil ulang. */
    public static synchronized void install(Context ctx) {
        if (installed || ctx == null) return;
        installed = true;
        final Context app = ctx.getApplicationContext();
        final Thread.UncaughtExceptionHandler previous =
                Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            try {
                record(app, "uncaught di thread " + thread.getName(), error);
            } catch (Throwable ignored) {
                // Pencatatan tidak boleh menghalangi handler sistem.
            }
            if (previous != null) {
                previous.uncaughtException(thread, error);
            } else {
                android.os.Process.killProcess(android.os.Process.myPid());
                System.exit(10);
            }
        });
    }

    /** Tulis stack trace ke file internal (sinkron, dibatasi ukurannya). */
    public static void record(Context ctx, String where, Throwable error) {
        if (ctx == null || error == null) return;
        try {
            String text = format(where, error);
            byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
            if (bytes.length > MAX_BYTES) {
                bytes = java.util.Arrays.copyOf(bytes, MAX_BYTES);
            }
            File f = new File(ctx.getFilesDir(), FILE_NAME);
            try (FileOutputStream out = new FileOutputStream(f, false)) {
                out.write(bytes);
                out.flush();
            }
        } catch (Throwable ignored) {
            // File tidak bisa ditulis: jangan tambah crash baru.
        }
    }

    public static String format(String where, Throwable error) {
        StringWriter sw = new StringWriter();
        PrintWriter pw = new PrintWriter(sw);
        pw.println("My Muses crash log");
        pw.println("Waktu: " + new SimpleDateFormat(
                "yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date()));
        pw.println("Android SDK: " + android.os.Build.VERSION.SDK_INT
                + " (" + android.os.Build.VERSION.RELEASE + ")");
        pw.println("Perangkat: " + android.os.Build.MANUFACTURER
                + " " + android.os.Build.MODEL);
        pw.println("Lokasi: " + where);
        pw.println();
        error.printStackTrace(pw);
        pw.flush();
        return sw.toString();
    }

    /** Isi crash terakhir yang belum ditangani pengguna, atau null. */
    public static String pending(Context ctx) {
        if (ctx == null) return null;
        try {
            File f = new File(ctx.getFilesDir(), FILE_NAME);
            if (!f.isFile() || f.length() == 0) return null;
            byte[] buf = new byte[(int) Math.min(f.length(), MAX_BYTES)];
            int read = 0;
            try (FileInputStream in = new FileInputStream(f)) {
                while (read < buf.length) {
                    int n = in.read(buf, read, buf.length - read);
                    if (n < 0) break;
                    read += n;
                }
            }
            if (read == 0) return null;
            return new String(buf, 0, read, StandardCharsets.UTF_8);
        } catch (Throwable t) {
            return null;
        }
    }

    public static void clear(Context ctx) {
        if (ctx == null) return;
        try {
            new File(ctx.getFilesDir(), FILE_NAME).delete();
        } catch (Throwable ignored) { }
    }
}

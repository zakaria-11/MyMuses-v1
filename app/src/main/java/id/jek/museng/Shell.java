package id.jek.museng;

import android.content.pm.PackageManager;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

import rikka.shizuku.Shizuku;

/**
 * Optional Shizuku shell (non-root). Used only to prepare permissions
 * (overlay, notifications, battery whitelist, install packages) and,
 * on explicit request, the system-wide proxy. The app works without it.
 */
public final class Shell {

    private static final long TIMEOUT_SECONDS = 10;

    private Shell() { }

    public static boolean shizukuReady() {
        try {
            return Shizuku.pingBinder()
                    && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean shizukuRunning() {
        try {
            return Shizuku.pingBinder();
        } catch (Throwable t) {
            return false;
        }
    }

    public static void requestShizuku(int code) {
        try {
            Shizuku.requestPermission(code);
        } catch (Throwable ignored) { }
    }

    public static String run(String command) throws Exception {
        if (!shizukuReady()) {
            throw new IllegalStateException(
                    "Shizuku belum siap. Nyalakan Shizuku lalu beri izin ke My Muses.");
        }
        Process p;
        try {
            java.lang.reflect.Method m = Shizuku.class.getDeclaredMethod(
                    "newProcess", String[].class, String[].class, String.class);
            m.setAccessible(true);
            p = (Process) m.invoke(null, new String[]{"sh", "-c", command}, null, null);
        } catch (Exception e) {
            Throwable cause = e.getCause();
            throw new IllegalStateException("Gagal memulai shell Shizuku: "
                    + (cause != null ? cause : e));
        }
        return runProcess(p);
    }

    private static String runProcess(Process p) throws Exception {
        StringBuilder out = new StringBuilder();
        StringBuilder err = new StringBuilder();
        Thread outThread = readerThread(p.getInputStream(), out);
        Thread errThread = readerThread(p.getErrorStream(), err);
        outThread.start();
        errThread.start();
        boolean finished;
        try {
            finished = p.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            p.destroy();
            throw new IllegalStateException("Perintah Shizuku dibatalkan");
        }
        if (!finished) {
            p.destroy();
            try {
                if (!p.waitFor(2, TimeUnit.SECONDS)) p.destroyForcibly();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                p.destroyForcibly();
            }
            joinQuietly(outThread);
            joinQuietly(errThread);
            throw new IllegalStateException(
                    "Perintah Shizuku timeout, proses dihentikan. Coba lagi.");
        }
        joinQuietly(outThread);
        joinQuietly(errThread);
        int code = p.exitValue();
        String outText;
        String errText;
        synchronized (out) { outText = out.toString().trim(); }
        synchronized (err) { errText = err.toString().trim(); }
        if (code != 0) {
            String detail = !errText.isEmpty() ? errText : outText;
            throw new IllegalStateException("Perintah gagal (" + code + ")"
                    + (detail.isEmpty() ? "" : ": " + detail));
        }
        return outText;
    }

    private static Thread readerThread(InputStream in, StringBuilder sink) {
        Thread t = new Thread(() -> {
            try (BufferedReader r = new BufferedReader(
                    new InputStreamReader(in, StandardCharsets.UTF_8))) {
                String line;
                while ((line = r.readLine()) != null) {
                    synchronized (sink) {
                        sink.append(line).append('\n');
                    }
                }
            } catch (Exception ignored) { }
        }, "shell-reader");
        t.setDaemon(true);
        return t;
    }

    private static void joinQuietly(Thread t) {
        try {
            t.join(1000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}

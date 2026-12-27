package id.jek.museng;

/**
 * SATU sumber versi My Muses. Gradle (app/build.gradle.kts) dan
 * build-manual.sh membaca file ini; kode memakai konstanta ini;
 * tests/check-version.py gagal bila README/kode lain menyimpang.
 * Naikkan versi HANYA di sini (+ judul README).
 * v1.0.0 = reset skema di repo baru bersih; CODE 1000 sengaja
 * di atas 434 (rilis lama 4.3.4) agar upgrade tetap monoton.
 */
public final class AppVersion {
    public static final int CODE = 1004;
    public static final String NAME = "1.1.3";

    private AppVersion() { }
}

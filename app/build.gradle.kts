plugins {
    id("com.android.application")
}

// SATU sumber versi: AppVersion.java (gate tests/check-version.py).
val appVersionSrc = file("src/main/java/id/jek/museng/AppVersion.java").readText()
val appVersionCode = Regex("CODE = (\\d+)").find(appVersionSrc)!!.groupValues[1].toInt()
val appVersionName = Regex("NAME = \"([^\"]+)\"").find(appVersionSrc)!!.groupValues[1]

android {
    namespace = "id.jek.museng"
    compileSdk = 35

    defaultConfig {
        applicationId = "id.jek.museng"
        minSdk = 29
        targetSdk = 35
        versionCode = appVersionCode
        versionName = appVersionName
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    // Komponen standar AndroidX + Material 3 (v4.0.0): ukuran APK
    // normal beberapa MB, tidak dipangkas demi kecil.
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.lifecycle:lifecycle-runtime:2.8.7")
    implementation("androidx.webkit:webkit:1.12.1")
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
}

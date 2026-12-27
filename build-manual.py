#!/usr/bin/env python3
"""Unduh dependensi AndroidX/Material v4.0.0 dari Maven resmi.

Daftar ini hasil resolusi Gradle Module Metadata (varian androidJvm,
versi tertinggi menang + dependencyConstraints) untuk:
appcompat 1.7.0, material 1.12.0, recyclerview 1.3.2,
lifecycle-runtime 2.8.7, webkit 1.12.1, shizuku 13.1.5.
Sama dengan yang dipilih Gradle/CI dari app/build.gradle.kts.
"""
import json, os, urllib.request

ROOT = os.path.dirname(os.path.abspath(__file__))
DEPS_DIR = os.path.join(ROOT, "build-manual", "deps")
GOOGLE = "https://dl.google.com/dl/android/maven2"
CENTRAL = "https://repo1.maven.org/maven2"

# (group, artifact, version, ext)
DEPS = [
    ("androidx.activity", "activity", "1.8.0", "aar"),
    ("androidx.annotation", "annotation-experimental", "1.4.1", "aar"),
    ("androidx.annotation", "annotation-jvm", "1.8.1", "jar"),
    ("androidx.appcompat", "appcompat-resources", "1.7.0", "aar"),
    ("androidx.appcompat", "appcompat", "1.7.0", "aar"),
    ("androidx.arch.core", "core-common", "2.2.0", "jar"),
    ("androidx.arch.core", "core-runtime", "2.2.0", "aar"),
    ("androidx.cardview", "cardview", "1.0.0", "aar"),
    ("androidx.collection", "collection", "1.1.0", "jar"),
    ("androidx.concurrent", "concurrent-futures", "1.1.0", "jar"),
    ("androidx.constraintlayout", "constraintlayout-solver", "2.0.1", "jar"),
    ("androidx.constraintlayout", "constraintlayout", "2.0.1", "aar"),
    ("androidx.coordinatorlayout", "coordinatorlayout", "1.1.0", "aar"),
    ("androidx.core", "core-ktx", "1.13.0", "aar"),
    ("androidx.core", "core", "1.13.0", "aar"),
    ("androidx.cursoradapter", "cursoradapter", "1.0.0", "aar"),
    ("androidx.customview", "customview-poolingcontainer", "1.0.0", "aar"),
    ("androidx.customview", "customview", "1.1.0", "aar"),
    ("androidx.documentfile", "documentfile", "1.0.0", "aar"),
    ("androidx.drawerlayout", "drawerlayout", "1.1.1", "aar"),
    ("androidx.dynamicanimation", "dynamicanimation", "1.0.0", "aar"),
    ("androidx.emoji2", "emoji2-views-helper", "1.3.0", "aar"),
    ("androidx.emoji2", "emoji2", "1.3.0", "aar"),
    ("androidx.fragment", "fragment", "1.5.4", "aar"),
    ("androidx.interpolator", "interpolator", "1.0.0", "aar"),
    ("androidx.legacy", "legacy-support-core-utils", "1.0.0", "aar"),
    ("androidx.lifecycle", "lifecycle-common-jvm", "2.8.7", "jar"),
    ("androidx.lifecycle", "lifecycle-livedata-core-ktx", "2.8.7", "aar"),
    ("androidx.lifecycle", "lifecycle-livedata-core", "2.8.7", "aar"),
    ("androidx.lifecycle", "lifecycle-livedata", "2.8.7", "aar"),
    ("androidx.lifecycle", "lifecycle-process", "2.8.7", "aar"),
    ("androidx.lifecycle", "lifecycle-runtime-android", "2.8.7", "aar"),
    ("androidx.lifecycle", "lifecycle-viewmodel-android", "2.8.7", "aar"),
    ("androidx.lifecycle", "lifecycle-viewmodel-savedstate", "2.8.7", "aar"),
    ("androidx.loader", "loader", "1.0.0", "aar"),
    ("androidx.localbroadcastmanager", "localbroadcastmanager", "1.0.0", "aar"),
    ("androidx.print", "print", "1.0.0", "aar"),
    ("androidx.profileinstaller", "profileinstaller", "1.3.1", "aar"),
    ("androidx.recyclerview", "recyclerview", "1.3.2", "aar"),
    ("androidx.resourceinspection", "resourceinspection-annotation", "1.0.1", "jar"),
    ("androidx.savedstate", "savedstate", "1.2.1", "aar"),
    ("androidx.startup", "startup-runtime", "1.1.1", "aar"),
    ("androidx.tracing", "tracing", "1.0.0", "aar"),
    ("androidx.transition", "transition", "1.5.0", "aar"),
    ("androidx.vectordrawable", "vectordrawable-animated", "1.1.0", "aar"),
    ("androidx.vectordrawable", "vectordrawable", "1.1.0", "aar"),
    ("androidx.versionedparcelable", "versionedparcelable", "1.1.1", "aar"),
    ("androidx.viewpager2", "viewpager2", "1.1.0-beta02", "aar"),
    ("androidx.viewpager", "viewpager", "1.0.0", "aar"),
    ("androidx.webkit", "webkit", "1.12.1", "aar"),
    ("com.google.android.material", "material", "1.12.0", "aar"),
    ("com.google.errorprone", "error_prone_annotations", "2.15.0", "jar"),
    ("com.google.guava", "listenablefuture", "1.0", "jar"),
    ("dev.rikka.shizuku", "aidl", "13.1.5", "aar"),
    ("dev.rikka.shizuku", "api", "13.1.5", "aar"),
    ("dev.rikka.shizuku", "provider", "13.1.5", "aar"),
    ("dev.rikka.shizuku", "shared", "13.1.5", "aar"),
    ("org.jetbrains.kotlin", "kotlin-stdlib-jdk7", "1.8.22", "jar"),
    ("org.jetbrains.kotlin", "kotlin-stdlib-jdk8", "1.8.22", "jar"),
    ("org.jetbrains.kotlin", "kotlin-stdlib", "1.8.22", "jar"),
    ("org.jetbrains.kotlinx", "kotlinx-coroutines-android", "1.7.3", "jar"),
    ("org.jetbrains.kotlinx", "kotlinx-coroutines-core-jvm", "1.7.3", "jar"),
    ("org.jetbrains", "annotations", "23.0.0", "jar"),
]

def main():
    os.makedirs(DEPS_DIR, exist_ok=True)
    result = []
    for group, artifact, version, ext in DEPS:
        fname = "%s-%s.%s" % (artifact, version, ext)
        dest = os.path.join(DEPS_DIR, fname)
        rel = "%s/%s/%s/%s" % (group.replace(".", "/"), artifact, version, fname)
        url = None
        if not os.path.exists(dest):
            last = None
            for repo in (GOOGLE, CENTRAL):
                try:
                    req = urllib.request.Request(
                        repo + "/" + rel,
                        headers={"User-Agent": "museng-build/4.0"})
                    with urllib.request.urlopen(req, timeout=60) as r:
                        data = r.read()
                    with open(dest, "wb") as f:
                        f.write(data)
                    url = repo + "/" + rel
                    break
                except Exception as e:  # coba repo berikutnya
                    last = e
            if url is None:
                raise SystemExit("gagal unduh %s: %s" % (rel, last))
        result.append({"group": group, "artifact": artifact,
                       "version": version, "ext": ext, "file": fname})
    with open(os.path.join(ROOT, "build-manual", "deps.json"), "w") as f:
        json.dump(result, f, indent=1)
    print("deps", len(result))

if __name__ == "__main__":
    main()

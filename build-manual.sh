#!/bin/sh
# Build manual tanpa Gradle daemon (javac + aapt2 + d8 + apksigner).
# v4.0.0: komponen standar AndroidX AppCompat + Material 3 +
# RecyclerView + Lifecycle. Dependensi diunduh dari Maven resmi
# (Google Maven / Maven Central) oleh build-manual.py; resource
# tiap AAR dikompilasi dan di-link bersama resource aplikasi,
# sama seperti yang dilakukan Gradle/AGP.
set -e
export JAVA_HOME=${JAVA_HOME:-$HOME/jdk17}
export PATH=$JAVA_HOME/bin:$PATH
BT=$HOME/android-sdk/build-tools/35.0.0
AJ=$HOME/android-sdk/platforms/android-35/android.jar
cd "$(dirname "$0")"
# Gate regresi sebelum build: semua tes JVM/bridge/statis/versi.
sh tests/run-all.sh
# SATU sumber versi dari AppVersion.java.
VERSION_CODE=$(sed -n 's/.*CODE = \([0-9]*\);.*/\1/p' app/src/main/java/id/jek/museng/AppVersion.java)
VERSION_NAME=$(sed -n 's/.*NAME = "\([^"]*\)";.*/\1/p' app/src/main/java/id/jek/museng/AppVersion.java)
mkdir -p build-manual/deps build-manual/gen

python3 build-manual.py

# Ekstrak AAR: classes.jar + res/ + package name untuk R.java.
python3 - <<'PY'
import json, os, re, shutil, zipfile
deps = json.load(open("build-manual/deps.json"))
meta = []
for d in deps:
    src = os.path.join("build-manual/deps", d["file"])
    out = os.path.join("build-manual/deps", d["artifact"] + "-" + d["version"])
    if d["ext"] == "aar":
        if os.path.isdir(out):
            shutil.rmtree(out)
        os.makedirs(out)
        with zipfile.ZipFile(src) as z:
            z.extractall(out)
        man = open(os.path.join(out, "AndroidManifest.xml"),
                   encoding="utf-8", errors="replace").read()
        m = re.search(r'package="([^"]+)"', man)
        pkg = m.group(1) if m else d["group"]
        meta.append({**d, "dir": out, "package": pkg,
                     "jar": os.path.join(out, "classes.jar"),
                     "res": os.path.join(out, "res")
                     if os.path.isdir(os.path.join(out, "res")) else None})
    else:
        meta.append({**d, "dir": None, "package": None,
                     "jar": src, "res": None})
json.dump(meta, open("build-manual/deps-meta.json", "w"), indent=1)
print("extracted", len(meta))
PY

# Merge + kompilasi resource aplikasi dan library.
python3 merge-res.py
rm -rf build-manual/gen
mkdir -p build-manual/gen
$BT/aapt2 compile --dir build-manual/merged-res -o build-manual/merged.zip

EXTRA_PACKAGES=$(python3 -c "
import json
pkgs = sorted({d['package'] for d in json.load(open('build-manual/deps-meta.json')) if d['package'] and d['res']})
print(':'.join(pkgs))")
$BT/aapt2 link -o build-manual/base.apk -I $AJ \
  --manifest app/src/main/AndroidManifest.xml \
  -A app/src/main/assets \
  --java build-manual/gen \
  --extra-packages "$EXTRA_PACKAGES" \
  --min-sdk-version 29 --target-sdk-version 35 \
  --version-code "$VERSION_CODE" --version-name "$VERSION_NAME" \
  build-manual/merged.zip

CP=$(python3 -c "
import json
print(':'.join(d['jar'] for d in json.load(open('build-manual/deps-meta.json'))))")
# Hapus SEMUA dex lama (classes.dex, classes2.dex, ... classesN.dex):
# sisa dex dari build sebelumnya yang ikut ter-zip bisa berisi class
# basi yang menutupi class baru (v4.0.3).
rm -rf build-manual/classes build-manual/app-classes.jar
rm -f build-manual/classes*.dex build-manual/unsigned.apk \
  build-manual/aligned.apk
mkdir -p build-manual/classes
find app/src/main/java build-manual/gen -name '*.java' > build-manual/sources.txt
javac -encoding UTF-8 -source 17 -target 17 \
  -cp "$AJ:$CP" \
  -d build-manual/classes @build-manual/sources.txt
(cd build-manual/classes && jar cf ../app-classes.jar .)
# shellcheck disable=SC2046
$BT/d8 --lib $AJ --min-api 29 --output build-manual \
  build-manual/app-classes.jar \
  $(python3 -c "
import json
import os; jars=[d['jar'] for d in json.load(open('build-manual/deps-meta.json'))]; rp='build-manual/deps/emoji2-1.3.0/libs/repackaged.jar'; jars.append(rp) if os.path.exists(rp) else None; print(' '.join(jars))")

python3 - <<'PY'
import glob, os, zipfile, shutil
shutil.copy('build-manual/base.apk', 'build-manual/unsigned.apk')
with zipfile.ZipFile('build-manual/unsigned.apk', 'a', zipfile.ZIP_DEFLATED) as z:
    for dex in sorted(glob.glob('build-manual/classes*.dex')):
        z.write(dex, os.path.basename(dex))
    # META-INF/services coroutines (d8 tidak menyalin resource jar).
    with zipfile.ZipFile(
            'build-manual/deps/kotlinx-coroutines-android-1.7.3.jar') as jar:
        for name in jar.namelist():
            if name.startswith('META-INF/services/'):
                z.writestr(name, jar.read(name))
PY
$BT/zipalign -f 4 build-manual/unsigned.apk build-manual/aligned.apk
# Keystore hilang = build GAGAL KERAS (P0 v4.3.3): kunci baru
# diam-diam membuat APK tidak bisa dipasang menimpa. Pembuatan
# kunci pertama hanya eksplisit ALLOW_NEW_KEYSTORE=1.
if [ ! -f build-manual/debug.keystore ]; then
  if [ "${ALLOW_NEW_KEYSTORE:-0}" != "1" ]; then
    echo "FAIL keystore build-manual/debug.keystore hilang."
    echo "Pulihkan keystore yang sama, atau ALLOW_NEW_KEYSTORE=1"
    echo "hanya untuk kunci pertama yang disengaja."
    exit 1
  fi
  keytool -genkeypair -keystore build-manual/debug.keystore \
    -storepass android -keypass android -alias androiddebugkey \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -dname 'CN=Android Debug,O=Android,C=US'
fi
mkdir -p "$HOME/workspace/your_files"
APK="$HOME/workspace/your_files/MyMuses-v$VERSION_NAME.apk"
$BT/apksigner sign --ks build-manual/debug.keystore --ks-pass pass:android \
  --key-pass pass:android --out "$APK" \
  build-manual/aligned.apk
$BT/apksigner verify --print-certs "$APK" | head -n 3
# Gate APK: verify-apk + assert fingerprint sertifikat terpasang.
# Build GAGAL bila tanda tangan beda dari yang terpasang di HP Aja.
sh tests/run-all.sh --apk-only "$APK"
ls -lh "$APK"
echo BUILD_OK

#!/bin/sh
# Gate regresi My Muses: tes JVM + bridge + cek statis + versi.
#   sh tests/run-all.sh              -> gate source (CI + pra-build)
#   sh tests/run-all.sh --apk-only X -> verify-apk + fingerprint X
#   sh tests/run-all.sh X.apk        -> gate source + APK X
# Dipanggil build-manual.sh dan CI (workflow yang sama).
set -e
cd "$(dirname "$0")/.."

APK=""
APK_ONLY=0
for arg in "$@"; do
  case "$arg" in
    --apk-only) APK_ONLY=1 ;;
    *) APK="$arg" ;;
  esac
done

JAVA_HOME=${JAVA_HOME:-$HOME/jdk17}
if [ -x "$JAVA_HOME/bin/java" ]; then
  PATH="$JAVA_HOME/bin:$PATH"
fi
export PATH

if [ "$APK_ONLY" -eq 0 ]; then
  AJ=${ANDROID_JAR:-$HOME/android-sdk/platforms/android-35/android.jar}
  if [ ! -f "$AJ" ] && [ -n "$ANDROID_HOME" ]; then
    AJ=$(ls "$ANDROID_HOME"/platforms/*/android.jar 2>/dev/null | sort | tail -n 1)
  fi
  if [ ! -f "$AJ" ]; then
    echo "FAIL android.jar tidak ditemukan (set ANDROID_JAR/ANDROID_HOME)"
    exit 1
  fi
  OUT=$(mktemp -d)
  trap 'rm -rf "$OUT"' EXIT
  echo "== Tes JVM =="
  javac -encoding UTF-8 -cp "$AJ" -d "$OUT" \
    app/src/main/java/id/jek/museng/AdaptiveCapPolicy.java \
    app/src/main/java/id/jek/museng/ApprovalPolicy.java \
    app/src/main/java/id/jek/museng/AppVersion.java \
    app/src/main/java/id/jek/museng/ApproveAllPolicy.java \
    app/src/main/java/id/jek/museng/BackPolicy.java \
    app/src/main/java/id/jek/museng/BridgeGatePolicy.java \
    app/src/main/java/id/jek/museng/CachePolicy.java \
    app/src/main/java/id/jek/museng/FileChooserParser.java \
    app/src/main/java/id/jek/museng/HubPolicy.java \
    app/src/main/java/id/jek/museng/FeedPolicy.java \
    app/src/main/java/id/jek/museng/ImePolicy.java \
    app/src/main/java/id/jek/museng/MotionPolicy.java \
    app/src/main/java/id/jek/museng/InternalIntentAuth.java \
    app/src/main/java/id/jek/museng/LinkPolicy.java \
    app/src/main/java/id/jek/museng/PanelLayoutPolicy.java \
    app/src/main/java/id/jek/museng/PreSendGate.java \
    app/src/main/java/id/jek/museng/SessionPoolPolicy.java \
    app/src/main/java/id/jek/museng/SettingsAccordionPolicy.java \
    app/src/main/java/id/jek/museng/ViewTreeGuard.java \
    app/src/main/java/id/jek/museng/WebPermissionPolicy.java \
    app/src/main/java/id/jek/museng/WebScrollPolicy.java \
    app/src/main/java/id/jek/museng/WebLoadPolicy.java \
    app/src/main/java/id/jek/museng/AuthStatePolicy.java \
    app/src/main/java/id/jek/museng/TowerLayoutPolicy.java \
    app/src/main/java/id/jek/museng/TeamCardPolicy.java \
    app/src/main/java/id/jek/museng/WebBubblePolicy.java \
    app/src/main/java/id/jek/museng/DeckPolicy.java \
    app/src/main/java/id/jek/museng/ChipLayoutPolicy.java \
    app/src/main/java/id/jek/museng/SheetStatePolicy.java \
    tests/*Test.java
  # Auto-discover tes JVM: daftar = file *Test.java di tests/
  # (FileChooserParserTest tanpa package dijalankan terpisah).
  TESTS=$(ls tests/*Test.java | sed 's|tests/||; s|\.java$||' \
      | grep -v '^FileChooserParserTest$' | sort)
  if [ -z "$TESTS" ]; then echo "FAIL tidak ada tes JVM"; exit 1; fi
  for t in $TESTS; do
    java -cp "$OUT" "id.jek.museng.$t" > "$OUT/$t.log" 2>&1 || {
      cat "$OUT/$t.log"; echo "FAIL $t"; exit 1; }
    tail -n 1 "$OUT/$t.log"
  done
  java -cp "$OUT" FileChooserParserTest
  echo "== Tes bridge =="
  node tests/bridge-send.test.js > "$OUT/bridge.log" 2>&1 || {
    cat "$OUT/bridge.log"; echo "FAIL bridge-send.test.js"; exit 1; }
  tail -n 1 "$OUT/bridge.log"
  echo "== Cek statis =="
  python3 tests/check-dialog.py
  python3 tests/check-view-tree.py
  python3 tests/check-version.py
  python3 tests/test_manifest_policy.py
  python3 tests/test_verify_apk_dex.py
  python3 tests/check-regressions.py > "$OUT/regressions.log" 2>&1 || {
    cat "$OUT/regressions.log"; echo "FAIL check-regressions.py"; exit 1; }
  tail -n 1 "$OUT/regressions.log"
fi

if [ -n "$APK" ]; then
  echo "== Verify APK =="
  python3 tests/verify-apk.py "$APK"
  echo "== Fingerprint sertifikat =="
  BT=${BUILD_TOOLS:-$HOME/android-sdk/build-tools/35.0.0}
  APKSIGNER="$BT/apksigner"
  if [ ! -x "$APKSIGNER" ] && [ -n "$ANDROID_HOME" ]; then
    APKSIGNER=$(ls "$ANDROID_HOME"/build-tools/*/apksigner 2>/dev/null | sort | tail -n 1)
  fi
  if [ -z "$APKSIGNER" ] || [ ! -x "$APKSIGNER" ]; then
    echo "FAIL apksigner tidak ditemukan (set BUILD_TOOLS/ANDROID_HOME)"
    exit 1
  fi
  EXPECTED=$(tr -d ' \n\r' < tests/expected-cert.txt)
  SIGN_LOG=$(mktemp)
  "$APKSIGNER" verify --verbose --print-certs "$APK" > "$SIGN_LOG" 2>&1 || {
    cat "$SIGN_LOG"; echo "FAIL apksigner verify"; exit 1; }
  # Tepat 1 signer, skema v2/v3 benar (P0 v4.3.3).
  SIGNERS=$(sed -n 's/^Number of signers: //p' "$SIGN_LOG" | head -n 1)
  if [ "$SIGNERS" != "1" ]; then
    cat "$SIGN_LOG"
    echo "FAIL jumlah signer $SIGNERS, harus tepat 1"
    exit 1
  fi
  if ! grep -Eq 'Verified using v[23] scheme.*: true' "$SIGN_LOG"; then
    cat "$SIGN_LOG"
    echo "FAIL skema tanda tangan v2/v3 tidak terverifikasi"
    exit 1
  fi
  echo "OK tepat 1 signer, skema v2/v3 terverifikasi"
  # Zipalign terverifikasi.
  ZIPALIGN="$BT/zipalign"
  if [ ! -x "$ZIPALIGN" ] && [ -n "$ANDROID_HOME" ]; then
    ZIPALIGN=$(ls "$ANDROID_HOME"/build-tools/*/zipalign 2>/dev/null | sort | tail -n 1)
  fi
  if [ -z "$ZIPALIGN" ] || [ ! -x "$ZIPALIGN" ]; then
    echo "FAIL zipalign tidak ditemukan"
    exit 1
  fi
  "$ZIPALIGN" -c 4 "$APK" || {
    echo "FAIL zipalign -c 4"; exit 1; }
  echo "OK zipalign terverifikasi"
  ACTUAL=$(sed -n 's/.*certificate SHA-256 digest: //p' "$SIGN_LOG" \
    | head -n 1 | tr -d ' :\n\r' | tr 'A-F' 'a-f')
  rm -f "$SIGN_LOG"
  if [ "$ACTUAL" != "$EXPECTED" ]; then
    echo "FAIL fingerprint sertifikat beda dari yang terpasang"
    echo "  harap: $EXPECTED"
    echo "  dapat: $ACTUAL"
    exit 1
  fi
  echo "OK fingerprint sertifikat identik yang terpasang"
fi

echo "RUN_ALL_OK"

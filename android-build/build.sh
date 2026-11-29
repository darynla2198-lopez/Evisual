#!/usr/bin/env bash
# Compila el APK de Evisual y lo firma con la llave de la app.
# Necesita: ANDROID_HOME (o ANDROID_SDK_ROOT), KS_FILE (llave PKCS12, alias evisual) y KS_PASS.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
B="$ROOT/android-build"
V=$(node -p "require('$ROOT/package.json').version")
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
cd "$B/android"
chmod +x gradlew
./gradlew --no-daemon assembleRelease
BT=$(ls -d "$SDK"/build-tools/* | sort -V | tail -1)
IN=app/build/outputs/apk/release/app-release-unsigned.apk
mkdir -p "$ROOT/dist"
"$BT/zipalign" -p -f 4 "$IN" /tmp/evisual-aligned.apk
"$BT/apksigner" sign --ks "$KS_FILE" --ks-type PKCS12 --ks-key-alias evisual --ks-pass env:KS_PASS --key-pass env:KS_PASS \
  --out "$ROOT/dist/Evisual-Android-$V.apk" /tmp/evisual-aligned.apk
rm -f "$KS_FILE"
"$BT/apksigner" verify --print-certs "$ROOT/dist/Evisual-Android-$V.apk" | head -3
ls -la "$ROOT/dist/Evisual-Android-$V.apk"

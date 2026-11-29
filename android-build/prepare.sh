#!/usr/bin/env bash
# Crea el proyecto Android de Evisual (Capacitor) a partir de la app web del repositorio.
# Uso: bash android-build/prepare.sh   (desde la raíz del repositorio)
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
B="$ROOT/android-build"
V=$(node -p "require('$ROOT/package.json').version")
IFS=. read -r MA MI PA <<< "$V"
CODE=$((MA * 10000 + MI * 100 + PA))

if command -v magick >/dev/null; then convert(){ magick "$@"; }; identify(){ magick identify "$@"; }; fi
command -v convert >/dev/null || command -v magick >/dev/null || { sudo apt-get update -qq && sudo apt-get install -y -qq imagemagick; }

cd "$B"
rm -rf www android
mkdir -p www
cp -r "$ROOT/index.html" "$ROOT/manifest.webmanifest" "$ROOT/version.json" "$ROOT/icons" "$ROOT/vendor" "$ROOT/fonts" www/
npm install --no-audit --no-fund
npx cap add android

A="$B/android/app/src/main"
cp "$B/src/MainActivity.java" "$B/src/EvisualPlugin.java" "$A/java/com/evisual/app/"

# Version
sed -i "s/versionCode 1$/versionCode $CODE/; s/versionName \"1.0\"/versionName \"$V\"/" "$B/android/app/build.gradle"

# Abrir PDF desde otras apps (Archivos, WhatsApp, Gmail, Drive…)
python3 - "$A/AndroidManifest.xml" <<'PY'
import sys
p = sys.argv[1]
s = open(p, encoding='utf-8').read()
filters = '''
            <intent-filter>
                <action android:name="android.intent.action.VIEW" />
                <category android:name="android.intent.category.DEFAULT" />
                <category android:name="android.intent.category.BROWSABLE" />
                <data android:scheme="content" />
                <data android:scheme="file" />
                <data android:mimeType="application/pdf" />
            </intent-filter>
            <intent-filter>
                <action android:name="android.intent.action.SEND" />
                <category android:name="android.intent.category.DEFAULT" />
                <data android:mimeType="application/pdf" />
            </intent-filter>
'''
assert s.count('</activity>') == 1
s = s.replace('</activity>', filters + '        </activity>')
open(p, 'w', encoding='utf-8').write(s)
PY

# Icono y pantalla de inicio de Evisual
RES="$A/res"
rm -rf "$RES/mipmap-anydpi-v26"
for d in mdpi:48 hdpi:72 xhdpi:96 xxhdpi:144 xxxhdpi:192; do
  dir="$RES/mipmap-${d%%:*}"; px="${d##*:}"; mkdir -p "$dir"
  convert "$ROOT/icons/icon-512.png" -resize "${px}x${px}" "$dir/ic_launcher.png"
  cp "$dir/ic_launcher.png" "$dir/ic_launcher_round.png"
  fg=$((px * 9 / 4))
  convert "$ROOT/icons/icon-512.png" -resize "$((fg * 2 / 3))x$((fg * 2 / 3))" -background none -gravity center -extent "${fg}x${fg}" "$dir/ic_launcher_foreground.png"
done
find "$RES" -name 'splash.png' | while read -r f; do
  sz=$(identify -format '%wx%h' "$f"); w=${sz%x*}; h=${sz#*x}; m=$(( (w < h ? w : h) / 4 ))
  convert -size "$sz" xc:white \( "$ROOT/icons/icon-512.png" -resize "${m}x${m}" \) -gravity center -composite "$f"
done

npx cap sync android
echo "Proyecto Android listo: Evisual $V (versionCode $CODE)"

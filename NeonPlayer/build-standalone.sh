#!/bin/bash
# Standalone build: aapt2 + javac + d8 + zipalign + apksigner (no Gradle needed)
set -e

SDK="${ANDROID_HOME:-$HOME/Android/Sdk}"
BT="$SDK/build-tools/34.0.0"
PLATFORM="$SDK/platforms/android-36/android.jar"
PROJ="$(cd "$(dirname "$0")" && pwd)/app/src/main"
WORK="$(mktemp -d)"
OUT="$(dirname "$0")/dist"
mkdir -p "$OUT" "$WORK/gen" "$WORK/compiled" "$WORK/classes"

"$BT/aapt2" compile --dir "$PROJ/res" -o "$WORK/compiled/res.zip"
"$BT/aapt2" link -o "$WORK/base.apk" -I "$PLATFORM" \
  --manifest "$PROJ/AndroidManifest.xml" --java "$WORK/gen" \
  --auto-add-overlay "$WORK/compiled/res.zip"

find "$PROJ/java" -name '*.java' > "$WORK/sources.txt"
find "$WORK/gen" -name 'R.java' >> "$WORK/sources.txt"

javac -source 1.8 -target 1.8 -nowarn -Xlint:-options \
  -classpath "$PLATFORM" -d "$WORK/classes" @"$WORK/sources.txt"

"$BT/d8" --release --min-api 24 --lib "$PLATFORM" --output "$WORK" \
  $(find "$WORK/classes" -name '*.class')

cp "$WORK/base.apk" "$WORK/unsigned.apk"
(cd "$WORK" && zip -q -j unsigned.apk classes.dex)
"$BT/zipalign" -f -p 4 "$WORK/unsigned.apk" "$WORK/aligned.apk"

if [ ! -f "$WORK/neon.keystore" ]; then
  keytool -genkeypair -keystore "$WORK/neon.keystore" -alias neon \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -storepass neonplayer -keypass neonplayer \
    -dname "CN=Neon Player, OU=Dev, O=Neon, L=City, C=RU"
fi
"$BT/apksigner" sign --ks "$WORK/neon.keystore" \
  --ks-pass pass:neonplayer --key-pass pass:neonplayer \
  --out "$OUT/NeonPlayer-v1.0.apk" "$WORK/aligned.apk"

"$BT/apksigner" verify "$OUT/NeonPlayer-v1.0.apk"
echo "APK: $OUT/NeonPlayer-v1.0.apk"

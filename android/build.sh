#!/bin/bash
# Build a signed debug APK with the plain Android SDK tools (no Gradle).
#   ./build.sh        -> build/Retune.apk
#   ./build.sh test   -> run the DSP checks on the desktop JVM
set -euo pipefail
cd "$(dirname "$0")"

export JAVA_HOME="${JAVA_HOME:-/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home}"
SDK="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
BT="$SDK/build-tools/36.0.0"
ANDROID_JAR="$SDK/platforms/android-36/android.jar"
OUT=build

if [[ "${1:-}" == "test" ]]; then
  rm -rf "$OUT/test" && mkdir -p "$OUT/test"
  "$JAVA_HOME/bin/javac" -d "$OUT/test" src/dev/songtuner/Dsp.java test/DspTest.java
  exec "$JAVA_HOME/bin/java" -cp "$OUT/test" dev.songtuner.DspTest
fi

rm -rf "$OUT" && mkdir -p "$OUT/res" "$OUT/gen" "$OUT/classes" "$OUT/dex"

"$BT/aapt2" compile --dir res -o "$OUT/res/res.zip"
"$BT/aapt2" link -o "$OUT/unsigned.apk" -I "$ANDROID_JAR" \
  --manifest AndroidManifest.xml --java "$OUT/gen" "$OUT/res/res.zip"

"$JAVA_HOME/bin/javac" -source 8 -target 8 -Xlint:-options -encoding UTF-8 \
  -bootclasspath "$ANDROID_JAR:$BT/core-lambda-stubs.jar" -d "$OUT/classes" \
  $(find src "$OUT/gen" -name '*.java')

"$BT/d8" --release --min-api 26 --lib "$ANDROID_JAR" --output "$OUT/dex" \
  $(find "$OUT/classes" -name '*.class')

(cd "$OUT/dex" && zip -q ../unsigned.apk classes.dex)
"$BT/zipalign" -f -p 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

KEYSTORE=debug.keystore
if [[ ! -f "$KEYSTORE" ]]; then
  "$JAVA_HOME/bin/keytool" -genkeypair -keystore "$KEYSTORE" -storepass android -keypass android \
    -alias songtuner -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Retune" >/dev/null 2>&1
fi
"$BT/apksigner" sign --ks "$KEYSTORE" --ks-pass pass:android --key-pass pass:android \
  --out "$OUT/Retune.apk" "$OUT/aligned.apk"
"$BT/apksigner" verify "$OUT/Retune.apk"
echo "Built $OUT/Retune.apk ($(du -h "$OUT/Retune.apk" | cut -f1))"

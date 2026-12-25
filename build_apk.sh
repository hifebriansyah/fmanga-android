#!/usr/bin/env bash
set -euo pipefail

PROJ="$(cd "$(dirname "$0")" && pwd)"
SDK="/opt/android-sdk"
BT="$SDK/build-tools/34.0.0"
PLATFORM="$SDK/platforms/android-34/android.jar"

cd "$PROJ"
rm -rf build
mkdir -p build/gen build/classes build/dex

"$BT/aapt2" compile --dir res -o build/res.zip
"$BT/aapt2" link -o build/unsigned.apk -I "$PLATFORM" --manifest AndroidManifest.xml build/res.zip --java build/gen

javac --release 8 -classpath "$PLATFORM" -d build/classes \
  build/gen/id/febri/fmanga/R.java \
  src/id/febri/fmanga/*.java

"$BT/d8" --lib "$PLATFORM" --output build/dex $(find build/classes -name '*.class')

python3 - <<'PY'
import zipfile
with zipfile.ZipFile("build/unsigned.apk", "a", compression=zipfile.ZIP_DEFLATED) as zf:
    zf.write("build/dex/classes.dex", "classes.dex")
PY

"$BT/zipalign" -f -p 4 build/unsigned.apk build/aligned.apk

KS="$HOME/.android/sumidoku-debug.keystore"
mkdir -p "$HOME/.android"
if [ ! -f "$KS" ]; then
  keytool -genkeypair -v -keystore "$KS" -storepass android -alias sumidoku -keypass android \
    -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=SumidokuNative,O=MF,C=ID" >/dev/null 2>&1
fi

"$BT/apksigner" sign --ks "$KS" --ks-pass pass:android --key-pass pass:android --out "$PROJ/fmanga.apk" build/aligned.apk
"$BT/apksigner" verify "$PROJ/fmanga.apk"
ls -lh "$PROJ/fmanga.apk"
echo "NATIVE_BUILD_DONE=1"

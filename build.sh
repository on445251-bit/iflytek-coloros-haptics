#!/usr/bin/env bash
set -euo pipefail
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/opt/android-sdk}}"
BT="$SDK/build-tools/35.0.0"
AJ="$SDK/platforms/android-35/android.jar"
XJ="${XPOSED_API_JAR:-libs/XposedBridgeApi-82.jar}"
OUT="${OUT_APK:-iflytek-coloros-haptics.apk}"
rm -rf build/gen build/obj build/dex build/res.zip build/unsigned.apk build/aligned.apk build/classes.dex
mkdir -p build/gen build/obj build/dex libs
"$BT/aapt2" compile --dir res -o build/res.zip
"$BT/aapt2" link -I "$AJ" --manifest AndroidManifest.xml -A assets --java build/gen -o build/unsigned.apk build/res.zip
find src build/gen -name '*.java' > build/sources.txt
javac --release 11 -encoding UTF-8 -cp "$AJ:$XJ" -d build/obj @build/sources.txt
find build/obj -name '*.class' > build/classes.txt
"$BT/d8" --release --min-api 33 --lib "$AJ" --output build/dex @build/classes.txt
cp build/dex/classes.dex build/classes.dex
python3 - <<'PY'
import zipfile
with zipfile.ZipFile('build/unsigned.apk','a',zipfile.ZIP_DEFLATED) as z:
    z.write('build/classes.dex','classes.dex')
PY
rm -f build/debug.keystore
keytool -genkeypair -keystore build/debug.keystore -storepass android -keypass android -alias build -keyalg RSA -keysize 2048 -validity 10000 -dname 'CN=YG, OU=Local, O=Local, C=CN' >/dev/null 2>&1
"$BT/zipalign" -f -p 4 build/unsigned.apk build/aligned.apk
"$BT/apksigner" sign --ks build/debug.keystore --ks-pass pass:android --key-pass pass:android --ks-key-alias build --out "$OUT" build/aligned.apk
"$BT/apksigner" verify --verbose "$OUT"
unzip -l "$OUT" | grep -E 'classes.dex|xposed_init'
ls -l "$OUT"

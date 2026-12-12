#!/usr/bin/env bash
# 用 Android SDK build-tools 直接出 APK（不用 gradle）
set -euo pipefail

SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [ -z "$SDK" ]; then
  for c in /usr/local/lib/android/sdk "$HOME/android-sdk" /opt/android-sdk; do
    [ -d "$c" ] && SDK="$c" && break
  done
fi
export ANDROID_HOME="$SDK"
BT="$SDK/build-tools/34.0.0"
PLAT="$SDK/platforms/android-34/android.jar"

# 回退：用机器上已有的最高版本 build-tools / platform
if [ ! -x "$BT/aapt2" ]; then
  for d in $(ls -d "$SDK"/build-tools/* 2>/dev/null | sort -V -r); do
    [ -x "$d/aapt2" ] && BT="$d" && break
  done
fi
if [ ! -f "$PLAT" ]; then
  for d in $(ls -d "$SDK"/platforms/android-* 2>/dev/null | sort -V -r); do
    [ -f "$d/android.jar" ] && PLAT="$d/android.jar" && break
  done
fi

echo "SDK=$SDK"
echo "BT=$BT"
echo "PLAT=$PLAT"
[ -x "$BT/aapt2" ] || { echo "aapt2 not found"; exit 1; }
[ -f "$PLAT" ] || { echo "android.jar not found"; exit 1; }

rm -rf out
mkdir -p out/classes

RES_ARGS=""
if [ -d res ]; then
  echo "== aapt2 compile res"
  "$BT/aapt2" compile --dir res -o out/res.zip
  RES_ARGS="-R out/res.zip --auto-add-overlay"
fi

echo "== aapt2 link"
"$BT/aapt2" link \
  -o out/base.apk \
  -I "$PLAT" \
  --manifest AndroidManifest.xml \
  --min-sdk-version 26 \
  --target-sdk-version 34 \
  --version-code "${VERSION_CODE:-2}" \
  --version-name "${VERSION_NAME:-1.1}" \
  $RES_ARGS

echo "== javac"
find src -name '*.java' > out/sources.txt
javac -encoding UTF-8 -source 1.8 -target 1.8 -bootclasspath "$PLAT" \
  -d out/classes @out/sources.txt

echo "== d8"
find out/classes -name '*.class' > out/classes.txt
"$BT/d8" --lib "$PLAT" --min-api 26 --output out $(cat out/classes.txt)

echo "== zip dex"
( cd out && zip -q base.apk classes.dex )

echo "== zipalign"
"$BT/zipalign" -f 4 out/base.apk out/aligned.apk

echo "== sign"
rm -f out/debug.keystore
keytool -genkeypair -keystore out/debug.keystore -storepass android -keypass android \
  -alias fuxi -keyalg RSA -keysize 2048 -validity 10000 \
  -dname "CN=fuxi-dualboot, O=fuxi, C=CN" >/dev/null 2>&1
"$BT/apksigner" sign \
  --ks out/debug.keystore --ks-pass pass:android --key-pass pass:android \
  --ks-key-alias fuxi \
  --out out/app-debug.apk out/aligned.apk

"$BT/apksigner" verify --print-certs out/app-debug.apk | head -5
ls -l out/app-debug.apk
echo "OK out/app-debug.apk"

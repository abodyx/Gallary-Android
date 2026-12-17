#!/bin/bash
set -e
cd "$(dirname "$0")"
SDK=$HOME/workspace/android-sdk
export JAVA_HOME=$SDK/jdk
export PATH=$JAVA_HOME/bin:$PATH
BT=$SDK/build-tools/34.0.0
AJAR=$SDK/platforms/android-34/android.jar
rm -rf build && mkdir -p build/gen build/classes build/dex
$BT/aapt2 compile --dir res -o build/res.zip
$BT/aapt2 link -o build/unsigned.apk -I $AJAR --manifest AndroidManifest.xml \
  --java build/gen --min-sdk-version 26 --target-sdk-version 34 \
  --version-code 70 --version-name 70.0 build/res.zip
javac -encoding UTF-8 -source 17 -target 17 -classpath $AJAR -d build/classes \
  $(find src build/gen -name '*.java')
$BT/d8 --lib $AJAR --min-api 26 --output build/dex build/classes/com/aboodi/gallery/*.class
(cd build/dex && zip -q ../unsigned.apk classes.dex)
$BT/zipalign -f 4 build/unsigned.apk build/aligned.apk
if [ ! -f debug.keystore ]; then
  keytool -genkeypair -keystore debug.keystore -storepass android -keypass android \
    -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Aboodi Gallery,O=Aboodi,C=SA" > /dev/null 2>&1
fi
mkdir -p $HOME/workspace/your_files
$BT/apksigner sign --ks debug.keystore --ks-pass pass:android \
  --out $HOME/workspace/your_files/aboodi-gallery.apk build/aligned.apk
$BT/apksigner verify --print-certs $HOME/workspace/your_files/aboodi-gallery.apk | head -3
$BT/aapt2 dump badging $HOME/workspace/your_files/aboodi-gallery.apk | head -5
ls -lh $HOME/workspace/your_files/aboodi-gallery.apk

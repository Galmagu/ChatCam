#!/usr/bin/env bash
set -eu
B="$ANDROID_HOME/build-tools/35.0.0"
J="$ANDROID_HOME/platforms/android-35/android.jar"
rm -rf out
mkdir -p out/classes
"$B/aapt2" compile --dir res -o out/res.zip
"$B/aapt2" link -I "$J" --manifest AndroidManifest.xml -o out/raw.apk out/res.zip
javac --release 8 -encoding UTF-8 -cp "$J" -d out/classes src/*.java
"$B/d8" --lib "$J" --min-api 29 --output out out/classes/studio/chatcam/local/*.class
cd out
zip -q raw.apk classes.dex
"$B/zipalign" -f 4 raw.apk aligned.apk
if [ -f ../local.jks ]; then cp ../local.jks debug.jks; else
keytool -genkeypair -keystore debug.jks -alias debug -storepass android -keypass android -keyalg RSA -validity 3650 -dname CN=ChatCam
fi
"$B/apksigner" sign --ks debug.jks --ks-pass pass:android --out ChatCam.apk aligned.apk
"$B/apksigner" verify --verbose ChatCam.apk

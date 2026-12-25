#!/bin/bash
# Builds android/out/unsigned.apk with the plain Android SDK tools.
set -euo pipefail
cd "$(dirname "$0")"
BT=$(ls -d "$ANDROID_HOME"/build-tools/3[45]* | sort -V | tail -1); PF=$ANDROID_HOME/platforms/android-34/android.jar
[ -f "$PF" ] || yes | "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" "platforms;android-34" >/dev/null
rm -rf out; mkdir -p out/classes out/gen
"$BT/aapt2" compile --dir res -o out/res.zip
"$BT/aapt2" link --java out/gen -o out/base.apk -I "$PF" --manifest AndroidManifest.xml --min-sdk-version 24 --target-sdk-version 34 --version-code 5 --version-name 5.0 out/res.zip
javac -source 11 -target 11 -encoding UTF-8 -classpath "$PF" -d out/classes $(find src out/gen -name '*.java')
"$BT/d8" --release --min-api 24 --lib "$PF" --output out $(find out/classes -name '*.class')
(cd out && zip -q base.apk classes.dex)
"$BT/zipalign" -f -p 4 out/base.apk out/unsigned.apk
cp "$BT/lib/apksigner.jar" out/
"$BT/aapt2" dump badging out/unsigned.apk | head -4

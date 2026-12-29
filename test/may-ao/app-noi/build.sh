#!/bin/bash
# Dựng app nói chuyện giả (chỉ để thử trên máy ảo): build.sh <file ra.apk> <platform.p12>
set -e
F=$(cd "$(dirname "$0")" && pwd)
BT=$ANDROID_HOME/build-tools/34.0.0
JAR=$ANDROID_HOME/platforms/android-34/android.jar
W=$(mktemp -d)
javac -nowarn -parameters -encoding utf-8 -source 8 -target 8 -cp "$JAR:$BT/core-lambda-stubs.jar" -d "$W/c" "$F/test/noi/Main.java" 2>&1 | grep -v JAVA_ || true
"$BT/d8" --min-api 28 --lib "$JAR" --output "$W" $(find "$W/c" -name '*.class') 2>&1 | grep -v JAVA_ || true
"$BT/aapt" package -f -M "$F/AndroidManifest.xml" -I "$JAR" -F "$W/a.apk"
(cd "$W" && zip -q a.apk classes.dex)
"$BT/apksigner" sign --ks "$2" --ks-pass pass:android --ks-key-alias platform --out "$1" "$W/a.apk"
rm -rf "$W"
echo "xong: $1"

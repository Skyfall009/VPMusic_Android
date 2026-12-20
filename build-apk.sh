#!/usr/bin/env bash
# Rebuild without Gradle. Requires JDK 17+, Android SDK 35, build-tools 35.0.0.
set -euo pipefail
cd "$(dirname "$0")"
: "${ANDROID_SDK_ROOT:=${ANDROID_HOME:-}}"
: "${ANDROID_SDK_ROOT:?Set ANDROID_SDK_ROOT to your Android SDK directory}"
BT="${BUILD_TOOLS_DIR:-$ANDROID_SDK_ROOT/build-tools/35.0.0}"
PLATFORM="${ANDROID_JAR:-$ANDROID_SDK_ROOT/platforms/android-35/android.jar}"
OUT="${OUTPUT_APK:-$PWD/VPMusic_Android.apk}"
mkdir -p build-manual/{gen,classes,dex}
rm -rf build-manual/{gen,classes,dex}
mkdir -p build-manual/{gen,classes,dex}
sed 's/<manifest /<manifest package="com.fryenet.vpmusic" /' app/src/main/AndroidManifest.xml > build-manual/AndroidManifest.xml
"$BT/aapt2" compile --dir app/src/main/res -o build-manual/resources.zip
"$BT/aapt2" link -o build-manual/base.apk -I "${RESOURCE_JAR:-$PLATFORM}" --manifest build-manual/AndroidManifest.xml --java build-manual/gen --min-sdk-version 28 --target-sdk-version 35 build-manual/resources.zip
if [[ -n "${ECJ_JAR:-}" ]]; then
    java -jar "$ECJ_JAR" -1.8 -proc:none -classpath "$PLATFORM" -d build-manual/classes $(find app/src/main/java build-manual/gen -name '*.java')
else
    javac -source 8 -target 8 -classpath "$PLATFORM" -d build-manual/classes $(find app/src/main/java build-manual/gen -name '*.java')
fi
"$BT/d8" --release --min-api 28 --lib "$PLATFORM" --output build-manual/dex $(find build-manual/classes -name '*.class')
(cd build-manual/dex && zip -q ../base.apk classes.dex)
"$BT/zipalign" -f -p 4 build-manual/base.apk build-manual/aligned.apk
"$BT/apksigner" sign --ks "${KEYSTORE:-signing/vpmusic-development.jks}" --ks-key-alias "${KEY_ALIAS:-vpmusic}" --out "$OUT" build-manual/aligned.apk
"$BT/apksigner" verify --verbose "$OUT"
echo "Built $OUT"

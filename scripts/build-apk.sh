#!/usr/bin/env bash
# Build the test APK directly with the Android SDK, without a Gradle daemon.
set -euo pipefail
project=$(cd "$(dirname "$0")/.." && pwd)
cd "$project"
sdk=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-"$HOME/Library/Android/sdk"}}
bt="$sdk/build-tools/35.0.0"
platform="$sdk/platforms/android-35/android.jar"
java_bin=${JAVA_HOME:+$JAVA_HOME/bin/}
version=$(awk '/^[[:space:]]*versionName / {gsub(/\047/,"",$2);print $2}' app/build.gradle)
code=$(awk '/^[[:space:]]*versionCode / {print $2}' app/build.gradle)
for required in "$platform" "$bt/aapt2" "$bt/d8" "$bt/zipalign" "$bt/apksigner"; do
    [[ -e "$required" ]] || { echo "Falta $required" >&2; exit 1; }
done
work=$(mktemp -d "${TMPDIR:-/tmp}/grain-build.XXXXXXXX")
trap 'rm -rf "$work"' EXIT
mkdir -p "$work"/{classes,gen,dex} releases
# Gradle supplies the manifest package and debug flag during its normal merge step.
sed -e 's/<manifest /<manifest package="studio.vhydra.grain" /' \
    -e 's/<application /<application android:debuggable="true" /' \
    app/src/main/AndroidManifest.xml > "$work/AndroidManifest.xml"
"$bt/aapt2" compile --dir app/src/main/res -o "$work/resources.zip"
"$bt/aapt2" link -o "$work/base.apk" -I "$platform" --manifest "$work/AndroidManifest.xml" \
    --min-sdk-version 34 --target-sdk-version 35 --version-code "$code" --version-name "$version" \
    --java "$work/gen" "$work/resources.zip"
find app/src/main/java "$work/gen" -name '*.java' > "$work/sources"
"${java_bin}javac" -encoding UTF-8 --release 17 -classpath "$platform" -d "$work/classes" @"$work/sources"
"${java_bin}jar" cf "$work/classes.jar" -C "$work/classes" .
"$bt/d8" --min-api 34 --lib "$platform" --output "$work/dex" "$work/classes.jar"
(cd "$work/dex" && zip -q -0 "$work/base.apk" classes*.dex)
"$bt/zipalign" -f 4 "$work/base.apk" "$work/aligned.apk"
key=${GRAIN_DEBUG_KEYSTORE:-"$HOME/.android/debug.keystore"}
if [[ ! -f "$key" ]]; then
    mkdir -p "$(dirname "$key")"
    "${java_bin}keytool" -genkeypair -keystore "$key" -storepass android -keypass android \
       -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Android Debug,O=Android,C=US"
fi
apk="releases/Grain-Launcher-$version-debug.apk"
"$bt/apksigner" sign --ks "$key" --ks-key-alias androiddebugkey --ks-pass pass:android \
    --key-pass pass:android --out "$work/signed.apk" "$work/aligned.apk"
"$bt/apksigner" verify "$work/signed.apk"
"$bt/zipalign" -c 4 "$work/signed.apk"
cp "$work/signed.apk" "$apk"
echo "$apk"

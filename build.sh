#!/bin/bash
# Builds build/babaos.apk with the installed Android SDK. No Gradle, no downloads.
set -euo pipefail
cd "$(dirname "$0")"
SDK="${ANDROID_HOME:-$HOME/Library/Android/sdk}"; BT="$SDK/build-tools/35.0.1"; JAR="$SDK/platforms/android-35/android.jar"
export JAVA_HOME="${JAVA_HOME:-$(/usr/libexec/java_home -v 21)}"
rm -rf build && mkdir -p build/assets/walls build/classes build/dex build/gen
cp assets/* NOTICE.txt build/assets/
cp player/Live.html build/assets/
for w in lake dunes alpine aurora silk afterglow ion orbit toronto sirocco evergreen; do cp wallpapers/$w.jpg wallpapers/$w-small.jpg build/assets/walls/; done
cp wallpapers/lake-front.png build/assets/walls/
"$BT/aapt2" compile --dir res -o build/res.zip
"$BT/aapt2" link -I "$JAR" --manifest AndroidManifest.xml -A build/assets --java build/gen -o build/babaos.base build/res.zip
"$BT/aapt2" link --debug-mode -I "$JAR" --manifest AndroidManifest.xml -A build/assets -o build/babaos-debug.base build/res.zip
"$JAVA_HOME/bin/javac" -nowarn -Xlint:-options --release 11 -classpath "$JAR" -d build/classes $(find src build/gen -name '*.java' | sed 's/ /\\ /g')
"$BT/d8" --release --min-api 28 --lib "$JAR" --output build/dex $(find build/classes -name '*.class')
# babaos.apk is the one to use. babaos-debug.apk also lets the tests change saved settings, and runs slower.
for n in babaos babaos-debug; do
  (cd build/dex && zip -q ../$n.base classes.dex)
  "$BT/zipalign" -f 4 build/$n.base build/$n.apk
  "$BT/apksigner" sign --ks "$HOME/.android/debug.keystore" --ks-pass pass:android --key-pass pass:android build/$n.apk
  rm build/$n.base
done
ls -l build/*.apk

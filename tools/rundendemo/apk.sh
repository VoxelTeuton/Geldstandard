#!/usr/bin/env bash
# Separate Test-App für Android 13 und neuer. Kein Eingriff in die Spiele-App.
set -euo pipefail
cd "$(dirname "$0")"
python3 bauen.py
sdk="${ANDROID_HOME:-$HOME/Android/Sdk}"
werkzeug="$sdk/build-tools/36.0.0"
plattform="$sdk/platforms/android-36/android.jar"
ausgabe="$(realpath ../../output)/Rundenvergleich-Demo.apk"
ordner="$(mktemp -d)"
trap 'rm -rf -- "$ordner"' EXIT
mkdir -p "$ordner"/{assets,klassen,bin,res/drawable}
cp ../../output/Rundenvergleich-Demo.html "$ordner/assets/runde.html"
cp ../../apps/android/src/main/res/drawable/katalog_ritter.webp "$ordner/res/drawable/ritter.webp"
"$werkzeug/aapt2" compile --dir "$ordner/res" -o "$ordner/res.zip"
"$werkzeug/aapt2" link -I "$plattform" --manifest AndroidManifest.xml -A "$ordner/assets" \
    -o "$ordner/inhalte.apk" "$ordner/res.zip"
javac --release 17 -classpath "$plattform" -d "$ordner/klassen" Runde.java
"$werkzeug/d8" --min-api 33 --lib "$plattform" --output "$ordner/bin" \
    "$ordner"/klassen/de/teutonstudio/rundendemo/*.class
(cd "$ordner/bin" && zip -q ../inhalte.apk classes.dex)
"$werkzeug/zipalign" -f 4 "$ordner/inhalte.apk" "$ordner/demo.apk"
"$werkzeug/apksigner" sign --ks "$HOME/.android/debug.keystore" --ks-key-alias androiddebugkey \
    --ks-pass pass:android --key-pass pass:android --v4-signing-enabled false --out "$ausgabe" "$ordner/demo.apk"
"$werkzeug/apksigner" verify --verbose "$ausgabe"
"$werkzeug/aapt2" dump badging "$ausgabe" | sed -n "1,12p"

#!/usr/bin/env bash
# Baut nur APKs. Das Tablet wird nicht automatisch angesprochen.
set -euo pipefail

rust_revision=a4b457f8cf6ad19a4587f9fae1c617226c83e4f3
if [[ $# -eq 1 && $1 == --optimiert ]]; then
    rust_revision=cc48309b65fa080c8bf3a725adc22201ae771ece
elif [[ $# -eq 2 && $1 == --revision ]]; then
    rust_revision=$(git rev-parse --verify --end-of-options "$2^{commit}")
elif [[ $# -ne 0 ]]; then
    echo "Aufruf: $0 [--optimiert | --revision COMMIT]" >&2
    exit 2
fi

root=$(git rev-parse --show-toplevel)
cd "$root"
: "${ANDROID_HOME:?Bitte ANDROID_HOME auf das Android SDK setzen}"
mkdir -p build
ziel=$(mktemp -d "$root/build/tablet-vergleich.XXXXXX")
echo "Ausgabe in $ziel"

for engine in filament rust; do
    extra=()
    if [ "$engine" = filament ]; then
        revision=28ada4df0362e2fde8e2ef09bf096639895a4716
    else
        revision="$rust_revision"
        extra=(engine)
    fi
    dir="$ziel/$engine"
    mkdir "$dir"
    git archive "$revision" -- gradle gradlew gradle.properties settings.gradle.kts \
        build.gradle.kts VERSION core apps/android apps/server adapters tools/simulation \
        testdaten assets/3d/spielbrett/glb "${extra[@]}" | tar -xf - -C "$dir"
    config="$dir/apps/android/build.gradle.kts"
    sed -i "/create(\"lasttest\")/,/matchingFallbacks/s/applicationIdSuffix = \".uitest\"/applicationIdSuffix = \".ab$engine\"/" "$config"
    grep -Fq ".ab$engine" "$config"
    printf 'sdk.dir=%s\n' "$ANDROID_HOME" > "$dir/local.properties"
    cp engine/tablet/EngineVergleichTest.kt \
        "$dir/apps/android/src/androidTest/java/de/teutonstudio/zentralbank/spielbrett/"
    (
        cd "$dir"
        ./gradlew --max-workers=3 -Dorg.gradle.jvmargs="-Xmx6g -Dfile.encoding=UTF-8" \
            -Pkotlin.compiler.execution.strategy=in-process -PuiPerformanceTest=true \
            :apps:android:assembleLasttest :apps:android:assembleLasttestAndroidTest
    )
done
echo "Beide APK-Paare liegen unter $ziel/{filament,rust}/apps/android/build/outputs/apk"

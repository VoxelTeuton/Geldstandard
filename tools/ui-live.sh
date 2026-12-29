#!/usr/bin/env bash
# Übergibt ein vollständiges Layout ausschließlich an das virtuelle Tablet.
set -euo pipefail

adb="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}}/platform-tools/adb"
if [[ $# != 1 ]]; then
    echo "Aufruf: bash tools/ui-live.sh <layout.json | - | reset>" >&2
    exit 2
fi
ziele=()
while read -r id status _; do
    if [[ $id == emulator-* && $status == device ]] &&
       [[ $("$adb" -s "$id" emu avd name | tr -d '\r' | sed -n '1p') == Tablet ]] &&
       [[ $("$adb" -s "$id" shell getprop ro.build.version.sdk) == 36 ]]; then
        ziele+=("$id")
    fi
done < <("$adb" devices)
if [[ ${#ziele[@]} != 1 ]]; then
    echo "Erwartet wird genau ein laufender Emulator Tablet mit API 36." >&2
    exit 1
fi

ziel=("$adb" -s "${ziele[0]}")
paket=de.teutonstudio.zentralbank.mk3test
"${ziel[@]}" shell pidof "$paket" >/dev/null || {
    echo "Bitte Geldstandard Live im Emulator öffnen." >&2
    exit 1
}
# Keine Layoutdaten als Shellcode auswerten. Erst die fertige Datei umbenennen.
layout='{}'
if [[ $1 != reset ]]; then
    layout=$(cat -- "$1")
fi
if [[ -z $layout || $(printf '%s' "$layout" | wc -c) -gt 32768 ]]; then
    echo "Das Layout muss zwischen 1 und 32768 Byte groß sein." >&2
    exit 1
fi
printf '%s' "$layout" | "${ziel[@]}" shell -T "run-as $paket sh -ec '
    cat > no_backup/ui-vorschau.tmp
    echo Warte > cache/ui-vorschau.status
    mv no_backup/ui-vorschau.tmp no_backup/ui-vorschau.json
    for i in \$(seq 1 50); do
        case \$(cat cache/ui-vorschau.status) in
            OK) echo Vorschau übernommen.; exit 0 ;;
            Fehler) echo Ungültiges Layout. Siehe Logcat Spielvorschau. >&2; exit 1 ;;
        esac
        sleep 0.1
    done
    echo Keine Rückmeldung von Geldstandard Live. >&2
    exit 1
'"

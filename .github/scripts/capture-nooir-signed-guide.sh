#!/usr/bin/env bash
set -euo pipefail
adb install guide-input/candidate.apk
adb shell mkdir -p /sdcard/Download
adb push guide-input/NooirQA.xtch /sdcard/Download/NooirQA.xtch
adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/NooirQA.xtch >/dev/null || true
adb shell wm size 1080x1920
adb shell wm density 420
# Exercise existing established UI navigation on the exact signed app.
# Preserve partial captures, but do not label failed navigation successful.
set +e
bash .github/scripts/universal-converter-ui-screenshots.sh
u=$?
bash .github/scripts/web-epub-ui-screenshots.sh
w=$?
set -e
printf 'universal=%s\nweb=%s\n' "$u" "$w" >> guide-input/PROVENANCE.txt
test "$u" = 0 && test "$w" = 0

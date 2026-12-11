#!/usr/bin/env bash
# Capture the actual Compose window, using only an isolated loopback fixture.
set -euo pipefail
out="$PWD/compose-visual-evidence"
mkdir -p "$out"
fixture_pid=""
app_pid=""
cleanup() {
  if [[ -n "$app_pid" ]]; then kill -- "-$app_pid" 2>/dev/null || true; fi
  if [[ -n "$fixture_pid" ]]; then kill "$fixture_pid" 2>/dev/null || true; fi
}
trap cleanup EXIT
# Retain the visible UI and last stage when a GUI assertion fails.
trap 'rc=$?; echo "GUI capture failed at line $LINENO (exit $rc)" >&2; import -window root "$out/compose-failure.png" 2>/dev/null || true; tail -n 35 "$out/application.log" >&2 || true; tail -n 25 "$out/fixture.log" >&2 || true; exit "$rc"' ERR
/usr/bin/python3 desktop/compose-preview/qa/preview_fixture.py > "$out/fixture.log" 2>&1 &
fixture_pid=$!
for i in {1..20}; do
  if curl -fsS http://127.0.0.1:4567/health >/dev/null 2>&1; then break; fi
  sleep 1
done
curl -fsS http://127.0.0.1:4567/health >/dev/null
setsid env NOOIR_COMPOSE_QA_CAPTURE=1 gradle -p desktop/compose-preview run --no-daemon > "$out/application.log" 2>&1 &
app_pid=$!
window=""
for i in {1..300}; do
  window="$(xdotool search --onlyvisible --name '^Nooir Hub.*Compose experiment$' 2>/dev/null | head -n 1 || true)"
  if [[ -n "$window" ]] && grep -Fxq LIBRARY_OK "$out/fixture.log" &&
     [[ "$(grep -c '^COVER_OK ' "$out/fixture.log" || true)" -ge 4 ]]; then
    break
  fi
  kill -0 "$app_pid"
  sleep 1
done
test -n "$window"
grep -Fxq STARTUP_LIBRARY_OK "$out/fixture.log"
grep -Fxq LIBRARY_OK "$out/fixture.log"
test "$(grep -c '^COVER_OK ' "$out/fixture.log" || true)" -ge 4
sleep 3
xdotool getwindowname "$window" > "$out/window.txt"
xdotool getwindowgeometry "$window" >> "$out/window.txt"
import -window "$window" "$out/compose-library.png"
test -s "$out/compose-library.png"
identify "$out/compose-library.png" >> "$out/window.txt"
printf 'Actual Compose application window; synthetic original cover art and library data; commit %s\n' "${GITHUB_SHA:-local}" > "$out/provenance.txt"

# The reviewed 1040x720 library screenshot has its first cover at x=105..277,
# y=166..412. Refuse other sizes rather than silently clicking the wrong UI.
geometry="$(xdotool getwindowgeometry --shell "$window")"
grep -qx 'WIDTH=1040' <<< "$geometry"
grep -qx 'HEIGHT=720' <<< "$geometry"
xdotool mousemove --window "$window" 190 280 click 1
for i in {1..30}; do
  if grep -q '^MANGA_OK 1$' "$out/fixture.log"; then break; fi
  sleep 1
done
grep -q '^MANGA_OK 1$' "$out/fixture.log"
sleep 3
import -window "$window" "$out/compose-manga-details.png"
test -s "$out/compose-manga-details.png"
identify "$out/compose-manga-details.png" >> "$out/window.txt"
# This confirms a real library-to-details action and chapter metadata request.
# Verified details capture has first chapter Read action at (970,384) after the selection toolbar.
xdotool mousemove --window "$window" 970 384 click 1
for i in {1..30}; do
  if grep -Fxq 'READER_OK 101' "$out/fixture.log" && grep -Fxq 'PAGE_OK 0' "$out/fixture.log"; then break; fi
  sleep 1
done
grep -Fxq 'READER_OK 101' "$out/fixture.log"
grep -Fxq 'PAGE_OK 0' "$out/fixture.log"
sleep 3
import -window "$window" "$out/compose-reader-page1.png"
test -s "$out/compose-reader-page1.png"
identify "$out/compose-reader-page1.png" >> "$out/window.txt"
# The actual 1040x720 reader capture places Next at (621,665)
# and Previous at (510,665). Verify real page requests, not just clicks.
xdotool key Right
for i in {1..30}; do
  if grep -Fxq 'PAGE_OK 1' "$out/fixture.log"; then break; fi
  sleep 1
done
grep -Fxq 'PAGE_OK 1' "$out/fixture.log"
for i in {1..30}; do
  if grep -Fxq 'QA_READER_VISIBLE 101 1 1' "$out/application.log"; then break; fi
  sleep 1
done
grep -Fxq 'QA_READER_VISIBLE 101 1 1' "$out/application.log"
sleep 3
import -window "$window" "$out/compose-reader-page2.png"
test -s "$out/compose-reader-page2.png"
identify "$out/compose-reader-page2.png" >> "$out/window.txt"
# Exact pixel comparison rejects identical screenshots after the next-page request.
if compare -metric AE "$out/compose-reader-page1.png" "$out/compose-reader-page2.png" null: 2>"$out/page-difference.txt"; then
  echo "Reader page did not visibly change" >&2
  exit 1
fi
xdotool key Left
for i in {1..30}; do
  if [[ "$(grep -Fxc 'PAGE_OK 0' "$out/fixture.log" || true)" -ge 2 ]]; then break; fi
  sleep 1
done
test "$(grep -Fxc 'PAGE_OK 0' "$out/fixture.log" || true)" -ge 2
sleep 3
import -window "$window" "$out/compose-reader-return-page1.png"
test -s "$out/compose-reader-return-page1.png"
# Test real immersive reader entry and restoration without reopening the chapter.
reader_before=$(grep -Fxc 'READER_OK 101' "$out/fixture.log" || true)
xdotool key F11
for i in {1..20}; do
  if grep -Fxq 'QA_READER_FULLSCREEN_ENTER' "$out/application.log"; then break; fi
  sleep 1
done
grep -Fxq 'QA_READER_FULLSCREEN_ENTER' "$out/application.log"
sleep 2
import -window root "$out/compose-reader-fullscreen.png"
test -s "$out/compose-reader-fullscreen.png"
xdotool key Escape
for i in {1..20}; do
  if grep -Fxq 'QA_READER_FULLSCREEN_EXIT' "$out/application.log"; then break; fi
  sleep 1
done
grep -Fxq 'QA_READER_FULLSCREEN_EXIT' "$out/application.log"
sleep 2
test "$(grep -Fxc 'READER_OK 101' "$out/fixture.log" || true)" = "$reader_before"
geometry="$(xdotool getwindowgeometry --shell "$window")"
grep -qx 'WIDTH=1040' <<< "$geometry"
grep -qx 'HEIGHT=720' <<< "$geometry"
# Test End and Home against real fixture page requests, then Escape.
xdotool key End
for i in {1..20}; do
  if grep -Fxq 'PAGE_OK 2' "$out/fixture.log"; then break; fi
  sleep 1
done
grep -Fxq 'PAGE_OK 2' "$out/fixture.log"
sleep 2
xdotool key Home
for i in {1..20}; do
  if [[ "$(grep -Fxc 'PAGE_OK 0' "$out/fixture.log" || true)" -ge 3 ]]; then break; fi
  sleep 1
done
test "$(grep -Fxc 'PAGE_OK 0' "$out/fixture.log" || true)" -ge 3
sleep 2
# Real reader mode switching and wheel zoom, without saving position or opening another chapter.
reader_before=$(grep -Fxc 'READER_OK 101' "$out/fixture.log" || true)
page1_before=$(grep -Fxc 'PAGE_OK 1' "$out/fixture.log" || true)
page2_before=$(grep -Fxc 'PAGE_OK 2' "$out/fixture.log" || true)
xdotool key F6
for i in {1..20}; do
  if grep -Fxq 'QA_READER_MODE Double page' "$out/application.log"; then break; fi
  sleep 1
done
grep -Fxq 'QA_READER_MODE Double page' "$out/application.log"
sleep 3
xdotool key Right
for i in {1..30}; do
  if [[ "$(grep -Fxc 'PAGE_OK 1' "$out/fixture.log" || true)" -gt "$page1_before" && "$(grep -Fxc 'PAGE_OK 2' "$out/fixture.log" || true)" -gt "$page2_before" ]]; then break; fi
  sleep 1
done
test "$(grep -Fxc 'PAGE_OK 1' "$out/fixture.log" || true)" -gt "$page1_before"
test "$(grep -Fxc 'PAGE_OK 2' "$out/fixture.log" || true)" -gt "$page2_before"
sleep 2
import -window "$window" "$out/compose-reader-double-page.png"
test -s "$out/compose-reader-double-page.png"
xdotool key F6
for i in {1..20}; do
  if grep -Fxq 'QA_READER_MODE Continuous' "$out/application.log"; then break; fi
  sleep 1
done
grep -Fxq 'QA_READER_MODE Continuous' "$out/application.log"
sleep 2
xdotool key Home
sleep 3
import -window "$window" "$out/compose-reader-continuous.png"
test -s "$out/compose-reader-continuous.png"
xdotool mousemove --window "$window" 540 370 keydown ctrl click 4 keyup ctrl
for i in {1..20}; do
  if grep -Eq '^QA_READER_CONTINUOUS_ZOOM (110|120|130|140|150|160|170|180|190|200)$' "$out/application.log"; then break; fi
  sleep 1
done
grep -Eq '^QA_READER_CONTINUOUS_ZOOM (110|120|130|140|150|160|170|180|190|200)$' "$out/application.log"
sleep 2
import -window "$window" "$out/compose-reader-continuous-zoom.png"
test -s "$out/compose-reader-continuous-zoom.png"
xdotool key F6
for i in {1..20}; do
  if [[ "$(grep -Fxc 'QA_READER_MODE Single page' "$out/application.log" || true)" -ge 2 ]]; then break; fi
  sleep 1
done
test "$(grep -Fxc 'QA_READER_MODE Single page' "$out/application.log" || true)" -ge 2
test "$(grep -Fxc 'READER_OK 101' "$out/fixture.log" || true)" = "$reader_before"
printf '%s\n' 'PASS: actual reader mode cycling, two-page fetch and continuous Ctrl-wheel zoom' >> "$out/window.txt"
sleep 2
# Cross chapter with the same next-page key; verify the actual foreground spread,
# not a speculative prefetch request. Then return to the previous chapter.
# The earlier End/Home test already emitted the same marker. Require a NEW
# foreground event before sending Right, or the key can race a page decode.
end_before=$(grep -Fxc 'QA_READER_VISIBLE 101 2 2' "$out/application.log" || true)
xdotool key End
for i in {1..30}; do
  if [[ "$(grep -Fxc 'QA_READER_VISIBLE 101 2 2' "$out/application.log" || true)" -gt "$end_before" ]]; then break; fi
  sleep 1
done
test "$(grep -Fxc 'QA_READER_VISIBLE 101 2 2' "$out/application.log" || true)" -gt "$end_before"
xdotool key Right
for i in {1..30}; do
  if grep -Fxq 'QA_READER_VISIBLE 102 0 0' "$out/application.log"; then break; fi
  sleep 1
done
grep -Fxq 'READER_OK 102' "$out/fixture.log"
grep -Fxq 'QA_READER_VISIBLE 102 0 0' "$out/application.log"
sleep 2
import -window "$window" "$out/compose-reader-next-chapter.png"
test -s "$out/compose-reader-next-chapter.png"
previous_count=$(grep -Fxc 'QA_READER_VISIBLE 101 2 2' "$out/application.log" || true)
xdotool key Left
for i in {1..30}; do
  if [[ "$(grep -Fxc 'QA_READER_VISIBLE 101 2 2' "$out/application.log" || true)" -gt "$previous_count" ]]; then break; fi
  sleep 1
done
test "$(grep -Fxc 'QA_READER_VISIBLE 101 2 2' "$out/application.log" || true)" -gt "$previous_count"
printf '%s\n' 'PASS: actual next/previous keys cross chapters with foreground page verification' >> "$out/window.txt"
xdotool key Escape
sleep 3
import -window "$window" "$out/compose-return-details.png"
test -s "$out/compose-return-details.png"

# Capture the chapter selection state before running the actual export engine test.
xdotool mousemove --window "$window" 948 344 click 1
sleep 1
xdotool mousemove --window "$window" 145 404 click 1
sleep 2
import -window "$window" "$out/compose-chapter-selection.png"
test -s "$out/compose-chapter-selection.png"
# The Export action is at the right edge of the selection toolbar.
xdotool mousemove --window "$window" 980 344 click 1
for i in {1..20}; do
  if grep -Fxq 'QA_EXPORT_DIALOG chapters=1' "$out/application.log"; then break; fi
  sleep 1
done
# A PNG alone does not prove that a modal opened.
grep -Fxq 'QA_EXPORT_DIALOG chapters=1' "$out/application.log"
sleep 2
# Include the modal dialog, which is a separate native window.
import -window root "$out/compose-export-dialog.png"
test -s "$out/compose-export-dialog.png"
# Enter a real output path through the visible field and trigger the actual Export button.
# Wait for actual text-field focus instead of guessing modal coordinates.
for i in {1..20}; do
  if grep -Fxq 'QA_EXPORT_PATH_FOCUSED' "$out/application.log"; then break; fi
  sleep 1
done
grep -Fxq 'QA_EXPORT_PATH_FOCUSED' "$out/application.log"
xdotool type --clearmodifiers --delay 1 "$out/compose-gui-export.xtc"
for i in {1..15}; do
  if grep -Fxq 'QA_OUTPUT_READY' "$out/application.log"; then break; fi
  sleep 1
done
grep -Fxq 'QA_OUTPUT_READY' "$out/application.log"
sleep 1
import -window root "$out/compose-export-ready.png"
for i in {1..20}; do
  if grep -Fxq 'QA_EXPORT_ACTION_FOCUSED' "$out/application.log"; then break; fi
  sleep 1
done
grep -Fxq 'QA_EXPORT_ACTION_FOCUSED' "$out/application.log"
xdotool key space
for i in {1..90}; do
  if grep -Fxq 'QA_EXPORT_COMPLETE' "$out/application.log"; then break; fi
  sleep 1
done
grep -Fxq 'QA_EXPORT_COMPLETE' "$out/application.log"
test -s "$out/compose-gui-export.xtc"
import -window root "$out/compose-export-complete.png"
for i in {1..20}; do
  if grep -Fxq 'QA_EXPORT_PREVIEW_FOCUSED' "$out/application.log"; then break; fi
  sleep 1
done
grep -Fxq 'QA_EXPORT_PREVIEW_FOCUSED' "$out/application.log"
xdotool key space
for i in {1..20}; do
  if grep -Fq 'QA_CONVERTED_FRAME page=1 count=' "$out/application.log"; then break; fi
  sleep 1
done
grep -Fq 'QA_CONVERTED_FRAME page=1 count=' "$out/application.log"
sleep 2
import -window root "$out/compose-converted-book-preview.png"
test -s "$out/compose-converted-book-preview.png"
# Capture a content page as well as the cover of the actual converted book.
xdotool key Right
for i in {1..20}; do
  if grep -Fq 'QA_CONVERTED_FRAME page=2 count=' "$out/application.log"; then break; fi
  sleep 1
done
grep -Fq 'QA_CONVERTED_FRAME page=2 count=' "$out/application.log"
sleep 1
import -window root "$out/compose-converted-manga-page.png"
# Return from the inspector, then dismiss the export modal.
xdotool key Escape
sleep 1
xdotool key Escape
sleep 1
xdotool mousemove --window "$window" 40 150 click 1
for i in {1..20}; do
  if grep -Fxq 'QA_UPDATES_READY' "$out/application.log"; then break; fi
  sleep 1
done
grep -Fxq 'QA_UPDATES_READY' "$out/application.log"
grep -Fxq UPDATES_OK "$out/fixture.log"
sleep 2
import -window "$window" "$out/compose-updates.png"
xdotool mousemove --window "$window" 40 213 click 1
for i in {1..20}; do
  if grep -Fxq 'QA_HISTORY_READY' "$out/application.log"; then break; fi
  sleep 1
done
grep -Fxq 'QA_HISTORY_READY' "$out/application.log"
grep -Fxq HISTORY_OK "$out/fixture.log"
sleep 2
import -window "$window" "$out/compose-history.png"
xdotool mousemove --window "$window" 40 341 click 1
sleep 2
import -window "$window" "$out/compose-more.png"
# Capture the real idle web, activity, and backup dialogs from the reviewed More screen.
# No source requests, downloads, restore mutations or personal files.
for spec in '216 QA_WEB_EDITOR_OPEN compose-web-editor.png' '288 QA_ACTIVITY_DIALOG_OPEN compose-activity-queue.png' '360 QA_BACKUP_DIALOG_OPEN compose-backup.png'; do
  read -r y marker filename <<< "$spec"
  xdotool mousemove --window "$window" 970 "$y" click 1
  for i in {1..20}; do
    if grep -Fxq "$marker" "$out/application.log"; then break; fi
    sleep 1
  done
  grep -Fxq "$marker" "$out/application.log"
  sleep 2
  import -window root "$out/$filename"
  test -s "$out/$filename"
  xdotool key Escape
  sleep 2
done
# Actual firmware-aware transfer chooser, no real reader or upload involved.
xdotool mousemove --window "$window" 970 432 click 1
for i in {1..20}; do
  if grep -Fxq 'QA_DEVICE_TRANSFER_HUB_OPEN' "$out/application.log"; then break; fi
  sleep 1
done
grep -Fxq 'QA_DEVICE_TRANSFER_HUB_OPEN' "$out/application.log"
sleep 2
import -window root "$out/compose-send-to-device.png"
test -s "$out/compose-send-to-device.png"
xdotool key Escape
sleep 2
# Open the source hub and capture its actual window, then click Local files.
xdotool mousemove --window "$window" 970 148 click 1
for i in {1..20}; do
  if grep -Fxq 'QA_UNIVERSAL_HUB_OPEN' "$out/application.log"; then break; fi
  sleep 1
done
grep -Fxq 'QA_UNIVERSAL_HUB_OPEN' "$out/application.log"
sleep 2
import -window root "$out/compose-universal-hub.png"
# Reviewed root screenshot: Local files centered at (568,305); active window can be the owner.
xdotool mousemove 568 305 click 1
for i in {1..20}; do
  if grep -Fxq 'QA_LOCAL_CONVERTER_OPEN' "$out/application.log"; then break; fi
  sleep 1
done
grep -Fxq 'QA_LOCAL_CONVERTER_OPEN' "$out/application.log"
sleep 2
import -window root "$out/compose-universal-converter.png"
test -s "$out/compose-universal-converter.png"
# Close the experimental app before the independent headless engine verification.
kill -- "-$app_pid" 2>/dev/null || true
wait "$app_pid" || true
app_pid=""
gradle -p desktop/compose-preview qaExport --no-daemon --stacktrace -PqaOutput="$out" > "$out/export-test.log" 2>&1
grep -Fxq 'PASS: selected chapter preview uses actual source pages and shared renderer' "$out/export-test.log"
test -s "$out/selected-chapter-live-preview.png"
grep -Fxq 'PASS: Compose export XTC and XTCH decoded successfully' "$out/export-test.log"
test "$(grep -Fxc 'CBZ_OK 101' "$out/fixture.log" || true)" -eq 3
if grep -Fxq 'REJECTED_OPERATION' "$out/fixture.log"; then
  echo "Unexpected fixture operation" >&2
  exit 1
fi

gradle -p desktop/compose-preview qaBackup --no-daemon --stacktrace > "$out/backup-test.log" 2>&1
grep -Fxq 'PASS: partial extension recovery preserves backup and continues after failure' "$out/backup-test.log"

gradle -p desktop/compose-preview qaCatalogInstall --no-daemon --stacktrace > "$out/catalog-test.log" 2>&1
grep -Fxq 'PASS: reviewed catalogue install and stale identity refusal' "$out/catalog-test.log"

gradle -p desktop/compose-preview qaLocalConverter --no-daemon --stacktrace -PqaOutput="$out" > "$out/local-converter-test.log" 2>&1
grep -Fxq 'PASS: local manga, PDF, EPUB conversion and decoded output' "$out/local-converter-test.log"

gradle -p desktop/compose-preview qaReaderTransfer --no-daemon --stacktrace > "$out/reader-transfer-test.log" 2>&1
grep -Fxq 'PASS: private reader address validation, multipart, duplicate refusal, exact ACK, size verification and source immutability' "$out/reader-transfer-test.log"
grep -Fxq 'PASS: compatible status preflight rejects unrelated servers before POST and preserves legacy firmware' "$out/reader-transfer-test.log"

gradle -p desktop/compose-preview qaPosition --no-daemon --stacktrace > "$out/position-test.log" 2>&1
grep -Fxq 'PASS: explicit position save, reopen, conflict and rewind refusal' "$out/position-test.log"

gradle -p desktop/compose-preview qaLiveSample --no-daemon --stacktrace > "$out/live-sample-test.log" 2>&1
grep -Fxq 'PASS: actual renderer sample preview, first chapter page and fixed device dimensions' "$out/live-sample-test.log"

gradle -p desktop/compose-preview qaSessionConversions --no-daemon --stacktrace > "$out/session-conversions-test.log" 2>&1
grep -Fxq 'PASS: app-owned conversion ordering, duplicate protection, cancellation and batch handoff' "$out/session-conversions-test.log"

gradle -p desktop/compose-preview qaComposeWebProjects --no-daemon --stacktrace > "$out/web-projects-test.log" 2>&1
grep -Fxq 'PASS: web project persistence, legacy compatibility, manual cover list validation and chapter inventory' "$out/web-projects-test.log"

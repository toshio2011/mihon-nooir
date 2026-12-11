#!/usr/bin/env bash
# Keep the pinned upstream generator unchanged, but reject failed downloads
# and incomplete ZIPs. Retry transient network failures only a bounded number
# of times. Run in the disposable pinned upstream checkout.
set -euo pipefail
test "$(git rev-parse HEAD)" = '40bc5da57820324ed0ae724cbbc020cc4673b594'
mkdir -p AndroidCompat/lib
log="$RUNNER_TEMP/nooir-stub-build.log"
entries="$RUNNER_TEMP/nooir-stubs.txt"
# Upstream's curl | base64 pipeline does not check HTTP failure. Bash exports
# this function to the generator without changing the pinned source recipe.
curl() {
  command curl --fail --show-error --silent --location \
    --retry 3 --retry-all-errors --retry-max-time 120 \
    --connect-timeout 20 --max-time 180 "$@"
}
export -f curl
for attempt in 1 2 3; do
  rm -f AndroidCompat/lib/android.jar
  if bash AndroidCompat/getAndroid.sh > "$log" 2>&1 &&
     test -s AndroidCompat/lib/android.jar &&
     python -c 'import sys,zipfile; z=zipfile.ZipFile(sys.argv[1]); assert z.testzip() is None; assert len(z.namelist())>1000' AndroidCompat/lib/android.jar &&
     jar tf AndroidCompat/lib/android.jar > "$entries" &&
     grep -Fx android/content/res/Configuration.class "$entries" &&
     grep -Fx android/webkit/RenderProcessGoneDetail.class "$entries"; then
    echo "PASS: complete pinned regenerated Android stub archive"
    exit 0
  fi
  echo "Pinned stub generation failed (attempt $attempt/3)" >&2
  tail -40 "$log" >&2
  if [ "$attempt" -lt 3 ]; then sleep "$((attempt * 10))"; fi
done
rm -f AndroidCompat/lib/android.jar
echo "Could not regenerate a valid pinned Android stub archive" >&2
exit 1

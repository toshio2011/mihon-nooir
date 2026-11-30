#!/usr/bin/env bash
set -euo pipefail
if [[ "${GITHUB_HEAD_REF:-}" != 'qa/self-update-android-20261130' ]]; then exit 0; fi
adb shell am instrument -w -r -e class eu.kanade.tachiyomi.ui.more.NooirSelfUpdateInstrumentedTest \
  dev.nooir.mihontrial.foss.test/androidx.test.runner.AndroidJUnitRunner | tee self-update-instrumentation.txt
grep -Fxq 'OK (4 tests)' self-update-instrumentation.txt
grep -Fxq 'INSTRUMENTATION_CODE: -1' self-update-instrumentation.txt
for test in officialReleaseAndArchitectureOnly checksumManifestRequiresOneExactEntry installedApkCannotBeReinstalledAsUpdate foreignAndCorruptApksRejected; do
  grep -Fq "INSTRUMENTATION_STATUS: test=$test" self-update-instrumentation.txt
done

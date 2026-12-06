# Suwayomi owned-upload repair: verified source provenance

> **6 December status:** the generated-source repaired backend passed native Windows isolated acceptance and is included in [retained test delivery](../../docs/NOOIR_HUB_TESTING.md). Production trust is unchanged. Earlier experimental checkpoints are historical; [release readiness](../../docs/NOOIR_HUB_RELEASE_READINESS.md) lists current gates.

Status: **diagnostic only**. This is not a release, installer, production trust policy, or claim of a reproducible binary.

## Exact tested inputs and evidence

| Input | Identity |
| --- | --- |
| Suwayomi upstream | [v2.4.2366 source commit](https://github.com/Suwayomi/Suwayomi-Server/tree/40bc5da57820324ed0ae724cbbc020cc4673b594) |
| Upstream license | MPL 2.0, [LICENSE at pinned commit](https://github.com/Suwayomi/Suwayomi-Server/blob/40bc5da57820324ed0ae724cbbc020cc4673b594/LICENSE) |
| Original diagnostic recipe | [7c48909d workflow](https://github.com/toshio2011/mihon-nooir/blob/7c48909de11c334bdb101f8bb589be5bc90e9a1c/.github/workflows/suwayomi-owned-upload-qa.yml) |
| Source-built diagnostic JAR SHA-256 | `a6dbea658c7d8f8a0a386083ccf06ea2f3410ce099d6b444eb063eec24f591ee` |
| Diagnostic source-build/native stress | [46591308195: 20/20 synthetic round trips](https://github.com/toshio2011/mihon-nooir/actions/runs/46591308195) |
| Actual packaged Windows acceptance | [46608587473: cancellation, confirmation and cached restart](https://github.com/toshio2011/mihon-nooir/actions/runs/46608587473) |

The official upstream release JAR is different and its existing SHA-256 pin must not be replaced with an arbitrary digest. The verified diagnostic JAR is intentionally temporary and QA-only.

## Reconstruct the source changes

On a disposable Linux checkout with Git, Python 3, JDK 21, curl, base64 and zip:

```sh
git clone https://github.com/Suwayomi/Suwayomi-Server.git upstream
git -C upstream checkout --detach 40bc5da57820324ed0ae724cbbc020cc4673b594
python3 desktop/backend-repair/apply_verified_patch.py upstream
git -C upstream diff --check
git -C upstream diff
(
  cd upstream
  mkdir -p AndroidCompat/lib
  bash AndroidCompat/getAndroid.sh
  jar tf AndroidCompat/lib/android.jar > /tmp/nooir-stub-entries.txt
  grep -Fx 'android/content/res/Configuration.class' /tmp/nooir-stub-entries.txt
  grep -Fx 'android/webkit/RenderProcessGoneDetail.class' /tmp/nooir-stub-entries.txt
  sha256sum AndroidCompat/lib/android.jar
  ./gradlew --no-daemon --max-workers=2 \
    '-Dorg.gradle.jvmargs=-Xmx8192m -XX:MaxMetaspaceSize=1024m -Dfile.encoding=UTF-8' \
    -Pkotlin.compiler.execution.strategy=in-process --stacktrace :server:shadowJar
)
```

Use sufficient RAM or the memory-aware Gradle settings in the original workflow. The upstream Android stub generator retrieves API 30 SDK stubs at fixed commit `6cd31be5e4e25901aadf838120d71a79b46d9add` and removes overlapping classes. The original test log is the source of the previously built byte identity. A fresh build may differ; never automatically trust or promote it merely because the same source recipe was used.

## Distribution gates (not yet satisfied)

- Review source ownership, bounded input handling, cancellation, restore queue behavior and expanded gzip limits; add deterministic deferred-read tests.
- Retain source and build changes, upstream MPL notices and all applicable third-party notices; verify dependencies and the regenerated stub redistribution terms before external distribution. Provide recipients the corresponding source and instructions as required by applicable licenses.
- Verify the rebuilt artifact, document provenance and digest, and repeat real-server and packaged acceptance against that exact binary. Do not relabel a scratch artifact as production.
- Review setup, upgrade and rollback against existing managed library data. Separate cache validation does not demonstrate existing-database migration safety. Never overwrite the official cache or kill an unrelated service.
- Prepare a version-matched Android candidate with the existing release signing identity through the authorized signing path. Do not publish or request physical-device testing before both packages are verified.


## Final bounded candidate — distinct from the original diagnostic

The original recipe above remains historical. The final candidate verified by run [46614944464](https://github.com/toshio2011/mihon-nooir/actions/runs/46614944464) has SHA-256 `2257819dedbbec1b381a11bd9e1463ee150a829b763796e2b90ccf5a9d88abd1`. Reconstruct its exact two source changes on a clean pinned upstream checkout using:

```sh
python3 desktop/backend-repair/apply_final_verified_patch.py upstream
git -C upstream diff --check
git -C upstream diff --full-index
```

Use the same stub generator and build instructions above; the final source recipe retains compressed ownership (32 MiB), validates nonempty expanded gzip (64 MiB), and accepts the already queued Idle state. The original artificial-delay experiment is not part of this final source. PR #180 checks the independently reconstructed diff and full blob identities against the retained build artifact; a new build is NOT presumed byte-identical or automatically trusted.

Evidence already collected:

- [#178](https://github.com/toshio2011/mihon-nooir/pull/178): 18/18 isolated migration/rollback/restore cycles across six native platforms, 72 normal owned process exits across attempts.
- [#179](https://github.com/toshio2011/mihon-nooir/pull/179): 101 independently readable notice entries and 71 exact same-physical-member aliases per archive, zero unmatched or unresolved notices; stub and dependency inventory complete. Alias evidence is not a separate extraction or proof of licensing compliance.
- [#181](https://github.com/toshio2011/mihon-nooir/pull/181): exact packaged Windows actual setup, cancellation, graceful closure, and read-only verification of matching manga/chapter, bookmark and page position after restart.
- [#182](https://github.com/toshio2011/mihon-nooir/pull/182): marked isolated QA data root accepted; unmarked, missing and overlapping default-library paths rejected; packaged persistence acceptance passed again. Ordinary official backend remains unchanged and its known intermittent multipart restore failure remains visible.

Remaining delivery gates: review redistribution obligations for modified MPL source, all resolved third-party dependencies, Android SDK stubs and bundled Java runtime; prepare corresponding source and required notices; verify a frozen exact candidate and a separately authorized stable-key Android signing path against the published v1.0.22 APK certificate, package, version and permissions. The current debug artifacts are not safe in-place upgrades. Keep patched QA opt-in and isolated; never write to the user's normal library during synthetic acceptance. No public release, licensing clearance or signing approval is inferred from these tests.

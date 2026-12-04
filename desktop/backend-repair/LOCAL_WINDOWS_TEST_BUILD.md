# Local Windows repaired-backend testing fallback

This is a **source build recipe**, not a downloadable desktop installer. It is an alternative to publicly redistributing the currently unresolved third-party runtime components. It reuses the accepted Windows workflow at 813e496fd3267052bad99ea301acc7fdd841c79b (run 47146120345), including actual migration, rollback, external synthetic JAR, extracted app setup, persistence and shutdown tests. No production trust change. The ordinary Windows library is never used for patched testing. For paired testing, use only the accepted signed Android replacement from PR #191 (run 47254563026, artifact 15806395635, SHA-256 `293509260bdc60142d023727ae290bac0179b73a784bda5ef17404c3c3199d25`). The original signed artifact 15786473349 is superseded. The Windows source build is separate; do not treat the Android debug APK produced by this branch as the accepted signed replacement.

Prerequisites: Windows x64, Git Bash, Git, authenticated gh CLI (read access only), Python 3.12, Temurin JDK 21 with JAVA_HOME, Gradle 8.12.1, PowerShell 7, sufficient disk/network, an interactive Windows session and a free localhost port 4567. Close the existing desktop application. Use a **new short directory** outside all existing libraries/checkouts. The recipe downloads pinned previous artifacts and verifies their SHA-256; if any expires, stop and recover the same verified inputs, do not substitute arbitrary files. Java runtime and dependencies are obtained locally from their original providers/build infrastructure, not redistributed by this script.

From Git Bash run:

```bash
bash desktop/backend-repair/build-local-nooir-windows.sh D:/nooir-local-qa-20261204
````

After all tests pass, `delivery/Nooir-Hub-Windows-Isolated-QA` contains the reconstructed application and locally built repaired backend. Run `delivery/Start-Nooir-Hub-Isolated-QA.ps1` using PowerShell 7. It sets a separate data directory and explicit QA marker; do not point it at your existing library. Matching generated source and evidence remain beside the local package. The wrapper passed on a native Windows hosted runner in [run 47267311540](https://github.com/toshio2011/mihon-nooir/actions/runs/47267311540), including real legacy 1.4 fixture execution, isolated packaged launch, setup cancel/confirm, bookmark/page persistence across restart, graceful shutdown, and source manifest verification. Evidence-only artifact 15810525403 contains no downloadable executable. A developer-owned Windows machine has not yet completed interactive acceptance; this is not a confirmed installer. The binary is rebuilt and checked locally rather than asserted byte-identical to an earlier runner. Do not publish it. Public distribution review remains separate.

The legacy desktop preview workflow on this reconstruction branch must retain the exact verified QA baseline and allow only the enumerated reconstruction paths. It must not upload compiled desktop binaries or run artifact-dependent packaging jobs on this branch; the dedicated native reconstruction workflow is the packaging proof. Keep public distribution gated until exact runtime/backend license, notice, and corresponding-source review is complete.

## Preserve pinned inputs before they expire

Save the original private GitHub artifact ZIPs (not extracted files or newly compressed copies) in an existing directory outside the build root. From Git Bash, while authenticated to the repository:

```bash
mkdir -p D:/nooir-qa-inputs
cd D:/nooir-qa-inputs
gh api repos/toshio2011/mihon-nooir/actions/artifacts/15518038470/zip > harness.zip
gh api repos/toshio2011/mihon-nooir/actions/artifacts/15445081508/zip > baseline.zip
printf '%s  %s\\n' 575ddbb130dc1bc935276eda19891b3a6bf18ba7feea1e9174c0caf626a6f045 harness.zip 0e29b6e7fd3f8d210c3fa19ae09d70f2e4beb6d90ad86301b8fa2f0b8bfbbaec baseline.zip | sha256sum -c -
```

Run from the reconstruction branch checkout, using a separate fresh build root:

```bash
NOOIR_QA_ARCHIVE_DIR=D:/nooir-qa-inputs bash desktop/backend-repair/build-local-nooir-windows.sh D:/nooir-local-qa-20261204
```

The wrapper now verifies and extracts both input archives before expensive source compilation. It uses a local archive when present, otherwise fetches the original artifact ID. Any checksum mismatch or unavailable archive stops the build; never silently substitute a different ZIP. The harness artifact expires 2026-12-04 17:41:35 UTC and baseline expires 2026-12-15 02:13:21 UTC. Keep all QA material private. The original harness ZIP was independently downloaded and its outer digest and both contained JAR hashes were checked on 2026-12-04. The new preflight code still requires native CI verification.

# Local Windows repaired-backend testing fallback

This is a **source build recipe**, not a downloadable desktop installer. It is an alternative to publicly redistributing the currently unresolved third-party runtime components. It reuses the accepted Windows workflow at 813e496fd3267052bad99ea301acc7fdd841c79b (run 47146120345), including actual migration, rollback, external synthetic JAR, extracted app setup, persistence and shutdown tests. No production trust change. The ordinary Windows library is never used for patched testing. For paired testing, use only the accepted signed Android replacement from PR #191 (run 47254563026, artifact 15806395635, SHA-256 `293509260bdc60142d023727ae290bac0179b73a784bda5ef17404c3c3199d25`). The original signed artifact 15786473349 is superseded. The Windows source build is separate; do not treat the Android debug APK produced by this branch as the accepted signed replacement.

Prerequisites: Windows x64, Git Bash, Git, authenticated gh CLI (read access only), Python 3.12, Temurin JDK 21 with JAVA_HOME, Gradle 8.12.1, PowerShell 7, sufficient disk/network, an interactive Windows session and a free localhost port 4567. Close the existing desktop application. Use a **new short directory** outside all existing libraries/checkouts. The recipe downloads pinned previous artifacts and verifies their SHA-256; if any expires, stop and recover the same verified inputs, do not substitute arbitrary files. Java runtime and dependencies are obtained locally from their original providers/build infrastructure, not redistributed by this script.

From Git Bash run:

```bash
bash desktop/backend-repair/build-local-nooir-windows.sh D:/nooir-local-qa-20261204
```

After all tests pass, `delivery/Nooir-Hub-Windows-Isolated-QA` contains the reconstructed application and locally built repaired backend. Run `delivery/Start-Nooir-Hub-Isolated-QA.ps1` using PowerShell 7. It sets a separate data directory and explicit QA marker; do not point it at your existing library. Matching generated source and evidence remain beside the local package. The wrapper passed on a native Windows hosted runner in [run 47267311540](https://github.com/toshio2011/mihon-nooir/actions/runs/47267311540), including real legacy 1.4 fixture execution, isolated packaged launch, setup cancel/confirm, bookmark/page persistence across restart, graceful shutdown, and source manifest verification. Evidence-only artifact 15810525403 contains no downloadable executable. A developer-owned Windows machine has not yet completed interactive acceptance; this is not a confirmed installer. The binary is rebuilt and checked locally rather than asserted byte-identical to an earlier runner. Do not publish it. Public distribution review remains separate.

The legacy desktop preview workflow on this reconstruction branch must retain the exact verified QA baseline and allow only the enumerated reconstruction paths. It must not upload compiled desktop binaries or run artifact-dependent packaging jobs on this branch; the dedicated native reconstruction workflow is the packaging proof. Keep public distribution gated until exact runtime/backend license, notice, and corresponding-source review is complete.

## Preserve pinned inputs before they expire

Save the original private GitHub artifact ZIPs (not extracted files or newly compressed copies) in an existing directory outside the build root. From Git Bash, while authenticated to the repository:

```bash
mkdir -p D:/nooir-qa-inputs
cd D:/nooir-qa-inputs
gh api repos/toshio2011/mihon-nooir/actions/artifacts/15518038470/zip > harness.zip
gh api repos/toshio2011/mihon-nooir/actions/artifacts/15445081508/zip > baseline.zip
printf '%s  %s\n' 575ddbb130dc1bc935276eda19891b3a6bf18ba7feea1e9174c0caf626a6f045 harness.zip 0e29b6e7fd3f8d210c3fa19ae09d70f2e4beb6d90ad86301b8fa2f0b8bfbbaec baseline.zip | sha256sum -c -
```

Run from the reconstruction branch checkout, using a separate fresh build root:

```bash
NOOIR_QA_ARCHIVE_DIR=D:/nooir-qa-inputs bash desktop/backend-repair/build-local-nooir-windows.sh D:/nooir-local-qa-20261204
```

The wrapper now verifies and extracts both input archives before expensive source compilation. It uses a local archive when present, otherwise fetches the original artifact ID. Any checksum mismatch or unavailable archive stops the build; never silently substitute a different ZIP. The harness artifact expires 2026-12-04 17:41:35 UTC and baseline expires 2026-12-15 02:13:21 UTC. Keep all QA material private. The original harness ZIP was independently downloaded and its outer digest and both contained JAR hashes were checked on 2026-12-04. The saved-archive path and full native reconstruction passed run [47295622919](https://github.com/toshio2011/mihon-nooir/actions/runs/47295622919), including transformed Skiko member and extracted native byte verification. Both original private input ZIPs have been independently checksum/CRC verified.

## Frozen source-delivery review manifest (not redistribution authorization)

For the historical package in run 47146120345, retain the following exact inputs and provenance. Reconcile all identities again against the actual delivered package; independently rebuilt JARs are not asserted byte-identical. Do not use expiring Actions artifact links as permanent public corresponding-source access.

| Component | Source identity and materials | Remaining delivery gate |
| --- | --- | --- |
| Nooir desktop integration | [fbfbb288](https://github.com/toshio2011/mihon-nooir/tree/fbfbb2885c9a35af1298ee894642bcb0e4179856), root MIT license blob b412e4997986a2b652eb72ab09d749973623e04a; preserve actual QA digest substitution and applicable upstream notices | Exact final application source and notices |
| Modified Suwayomi backend | [40bc5da5](https://github.com/Suwayomi/Suwayomi-Server/tree/40bc5da57820324ed0ae724cbbc020cc4673b594), MPL-2.0, three modified files; source archive 15747058416 SHA-256 6d2117edfe74f00b00186ee85bca846055157df57753e98508a268b1611c5c52 | Provide corresponding covered source for final executable and durable recipient access |
| Generated Android declarations | [framework revision](https://github.com/aosp-mirror/platform_frameworks_base/tree/34a1b9c951c38537ab96b69bc308f6e0884823f5), API signature SHA-256 6d47e06890825e07701ab909a2d0d0dd9ce70e2110358b1df353379aa2c38418, NOTICE blob 4e699635e0418df49ba5b11631d001ad6a641ca6, Metalava 1.0.0-alpha12 and exact normalization recipe | Determine applicable declaration and generator output licensing; preserve required notices and modifications |
| Both Java runtime images | Temurin 21.0.13.1+2, [JDK source revision](https://github.com/adoptium/jdk21u/tree/8799347eca78943c35c07c3b1842df37f0467f11), LICENSE blob 8b400c7ab81b7b18baff3f81d597f5e511883134, ADDITIONAL_LICENSE_INFO blob ff700cd09f6ea0cc497f68169fd5c210bdaa7c2b; [build revision](https://github.com/adoptium/temurin-build/tree/8d9fd6fa96e5066571a13823b07c2934e5958d8b), Apache-2.0 build LICENSE blob d5dd862b1759bce588502bc0a7d4040e5fa9154e | Obtain exact corresponding source and build materials, retain runtime legal files, verify final runtime provenance |
| Desktop and backend dependencies | Inventory artifact 15746508472; attribution artifact 15778926434; Skiko verification artifact 15823246329 | Resolve native and nested/shaded components, fulfill applicable source and notice requirements |

Independent owner-side review on 2026-12-04 verified source archive outer digest, ZIP CRC, all 25 internal manifest entries, all 956 tracked source member SHA-256 values, and all 1,961 normalized Java source member SHA-256 values against the supplied manifests. The generated Java files contain no explicit copyright/license keyword in their first 1,000 bytes (limited header check, not a license determination). The historical archive's backend runtime record identifies 367cd587082970b7fa2b2b4821aac2c3af4a588e236a5e354130cfe6b3f183bf; match exact rebuilt final candidate before delivery. The notice consolidation retains 565 non-class occurrences / 114 distinct raw notice blobs; two compiled Bouncy Castle LICENSE.class occurrences are not legal text. Original evidence is preserved. These findings do not grant permission to distribute. No application change, build repetition, production trust change, release or package upload is required for this documentation update.

## External Java 21 backend experiment (2026-12-04)

The latest QA-only wrapper changes the scratch rebranded Windows build to use an explicitly selected external `java.exe` instead of copying the full backend JDK into the package. The Compose launcher still includes its private UI runtime. This is a narrower distribution experiment, not blanket licensing clearance. The original successful bundled-runtime evidence remains historical; the external variant must pass a new native acceptance run. The launcher requires a trusted, separately installed Java 21 JDK and `JAVA_HOME`; for the managed backend the QA-only application requires an absolute, existing executable outside the package. The recipe records the exact scratch application patch and external executable hash/version, asserts the absence of `backend-java`, and retains the existing isolated setup, cache, migration, persistence and graceful shutdown checks. The production Java selection and Android application sources are unchanged. No executable upload, public release or final redistribution authorization. The remaining private Compose runtime, backend/generated declarations and other native/shaded components still require their applicable obligations to be met.

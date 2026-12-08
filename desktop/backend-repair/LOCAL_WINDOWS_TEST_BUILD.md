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


## Agreed completion plan — 2026-12-04 (single continuation checkpoint)

Owner agreed after the release-readiness audit: finish the existing Nooir Hub update, preserve completed work, and stop cycling through redundant QA experiments. This is the controlling continuation checklist for the current candidate, not permission to publish or merge. Earlier notes describe historical experiments and do not supersede this checklist.

### Freeze and retain

- Public baseline: [v1.0.22](https://github.com/toshio2011/mihon-nooir/releases/tag/v1.0.22), already released for Android and desktop on 2026-11-30. Do not treat desktop as a new application.
- Shared application baseline: `fbfbb2885c9a35af1298ee894642bcb0e4179856` (#186), descended from public v1.0.22 and including #168 selected-page preview. Preserve reader, converter, branding, device-transfer, backup and existing updater/install identity.
- Accepted Android hotfix: #191, `0f19422f2f6a2f76c8e74dbccd0cfacd326b0184`; signed run 47254563026, artifact 15806395635 (expires 2026-12-11 03:36:07 UTC), SHA-256 `293509260bdc60142d023727ae290bac0179b73a784bda5ef17404c3c3199d25`. Owner accepted the Live Preview crash fix on a real device; not exhaustive feature acceptance. Superseded artifact 15786473349 must not be used.
- Windows reconstruction: #190 at `14bf0aa6f84984801134ce7f295184e49d741faa`; external Java experiment passed native run [47315508015](https://github.com/toshio2011/mihon-nooir/actions/runs/47315508015), evidence-only artifact 15832671907. Regression runs 47315551322 (Windows) and 47315551331 (Android) succeeded. Scratch QA application still uses the isolated repaired backend; not production integration. Full backend JDK removed, private Compose UI runtime retained. Current variant requires separately installed Java 21. Earlier package inventory is historical, not the inventory of the changed package.
- Retain #180, #188 and prior passing evidence. Preserve exact original private input archives; harness expires 2026-12-04 17:41:35 UTC, baseline 2026-12-15 02:13:21 UTC. Check availability and digests before using, do not substitute unknown binaries.

### Ordered remaining work

- [x] Freeze feature scope and identify the actual public baseline and tested source revisions.
- [x] Verify repaired backend, synthetic legacy fixture, migration/rollback, packaged persistence and graceful shutdown, saved-archive recovery and external Java variant. Do not rerun unchanged passing tests merely to report progress.
- [ ] Consolidate a single traceable release-candidate lineage from the accepted Android head, preserving the shared desktop source and exact verified repair. Record the integration diff, separate QA-only safeguards from production behaviour, and establish a production backend trust/lifecycle plan. Do not silently promote a QA digest or abandon the repair. Preserve the accepted signed APK for testing until a materially changed Android candidate is needed.
- [ ] Close the specific distribution gaps: exact generated framework declarations and generator-output attribution, native/shaded dependency obligations, private Compose runtime corresponding source and notices, exact final backend source and durable recipient access. Review the actual final package, not historical inventory alone. Record each component's decision/evidence and explicit unresolved items. Obtain qualified/owner review where necessary; no blanket legal approval inferred from successful tests.
- [ ] Produce an actual downloadable Windows test package with required source/notices and documented Java prerequisite if retained. Confirm it is runnable, matches recorded hashes and protects the existing library. Test the integrated delta and final packaged bytes once; repeat only for a concrete failure or material change.
- [ ] Paired test readiness: accepted signed Android APK plus downloadable Windows package, exact versions, hashes and links; owner completes hands-on tests of reader/preview/converter, backup/restore, progress, restart and upgrade/rollback as applicable. A source-build recipe or evidence-only ZIP does not meet this gate.
- [ ] Official release only after owner acceptance and distribution review: choose successor version consistently across platforms, verify existing updater asset naming, signed upgrade and data preservation, publish release notes and authorized packages. Current internal candidates still use 1.0.22. Do not publish merely to test the updater.

### Anti-loop rules

1. One controlling checklist, one candidate lineage; new branch/experiment only for a named blocker that cannot be addressed in the current path. Record why and how it rejoins the candidate.
2. No new features, speculative refactoring, arbitrary backend replacement, repeated passing CI or packaging redesign without a demonstrated need. Fix actual failures and verify the affected delta.
3. Do not confuse technical completion, paired test readiness, and release readiness. Report the exact remaining gate, actual changed files/commit, observed result and next actionable item. If blocked, identify the blocker rather than repeat success summaries.
4. No public release, merge into main, production trust change or signing change without the appropriate owner approval and evidence. Do not remove distribution safeguards just to produce a download.
5. Success for the current goal means two usable downloadable candidates in the owner's hands, not another evidence archive. Stop feature development until that acceptance is complete.



## Integrated candidate continuation — 2026-12-07

The staged reconstruction wrapper now checks out the exact accepted Android/shared application commit `ca23f00aeb6323f2837660fd7635f24ec4aaba4d` rather than the historical rebrand commit `fbfbb288`. The Android candidate passed general CI [47783217904](https://github.com/toshio2011/mihon-nooir/actions/runs/47783217904) and focused migration, backup and download compatibility CI [47783218064](https://github.com/toshio2011/mihon-nooir/actions/runs/47783218064). Both scratch ComposeBackend patch anchors match exactly. The old Windows native results are evidence for the previous app, not acceptance of this changed application pin. The original wrapper remains available at `10e7bb294`.

Reconstruction still needs the two exact private original ZIPs with the digests above. The recorded harness expiry (2026-12-04) has passed; access to an independently preserved exact archive has not been established in this session. Do not launch a redundant hosted reconstruction that depends on an expired archive or substitute unknown inputs. Recover the saved original archive or explicitly establish a fresh reproducible fixture with separate provenance and validate only the affected gate. The previously signed Android artifact 15806395635 remains available until 2026-12-11 03:36 UTC, but does not contain the new Mihon backports; the new debug APK is not an in-place upgrade candidate. The source review artifact 15747058416 remains listed until 2026-12-17; archive accessibility and final-package compliance are separate. No production backend trust change, downloadable integrated Windows package, signing or release is established by this update.


## Recovered harness checkpoint — 2026-12-08

Recovery run [47889859416](https://github.com/toshio2011/mihon-nooir/actions/runs/47889859416) passed all steps, rebuilding the diagnostic harness using the original source at `ec041ec7258c1cd8ff73ae2baf3a33df0df8b2a5` and exact original baseline archive 15445081508. New QA-only artifact [16092500095](https://github.com/toshio2011/mihon-nooir/actions/runs/47889859416/artifacts/16092500095) has outer SHA-256 `e4b6cc33977739986f8dd81858fd5302682f12ab8e2cda30f42911b160c82a1b` and expires 2026-12-21 18:22:54 UTC. The updated wrapper pins the new ID and digest and checks both JAR and source manifests plus recovery provenance. Use this new exact ZIP if exercising the saved archive path; the historical 15518038470 instructions above apply only to the historical wrapper. The new harness is not asserted byte-identical and has not yet executed native acceptance. Baseline archive ID and digest unchanged; it expires 2026-12-15 02:13:21 UTC. The integrated native Windows workflow is evidence-only; no downloadable executable or distribution clearance. Preserve existing library and official backend trust.


## Controlling continuation update — 2026-12-08 (owner-agreed priorities)

This checkpoint supersedes earlier pending-status statements, not the original safety and distribution gates. Keep one application candidate lineage, preserve passing evidence, and do not start another feature cycle before paired acceptance.

### Current verified progress

- Application source: `ca23f00aeb6323f2837660fd7635f24ec4aaba4d` (PR #192). Stable Mihon v0.21.3 pin remains `feadad5e1e2bf638be6e2ca317d11657b09d4596`; selected unreleased fixes only, not full preview parity.
- Android general run [47783217904](https://github.com/toshio2011/mihon-nooir/actions/runs/47783217904): build and panel/ZIP emulator smoke passed, long PDF smoke skipped. Debug artifact 16043124787 is not a safe in-place upgrade. Focused run [47783218064](https://github.com/toshio2011/mihon-nooir/actions/runs/47783218064): synthetic migration SQL and selected backup serialization/download naming unit tests passed.
- Recovered harness run 47889859416 passed; integrated native Windows [47890266792](https://github.com/toshio2011/mihon-nooir/actions/runs/47890266792) passed every step using the new pinned harness, unchanged historical baseline and ca23f00 application source. Logs confirm synthetic official→patched→official preservation, invalid backup bounds, Android/desktop backup interoperability fixtures, actual synthetic legacy 1.4 source fixture on official and generated backend, real packaged setup cancellation/confirmation, matching manga/chapter/bookmark/page across restart, two normal owned-child exits and port release, exact source archive review (956 tracked and 1,961 generated Java files), external Java 21, and exact Skiko transformed/native member identity. These are isolated synthetic tests, not unrestricted compatibility or real-library acceptance.
- Windows evidence-only artifact 16092119398, SHA-256 `657c1ef9449095880842fe595e67ce943be25f3c74f09a590b1863dbad737432`, expires 2026-12-21 18:38:33 UTC. The executable and build output were removed by the workflow. No downloadable integrated Windows executable exists yet. Review final inventory (47 JARs, 323 notice entries, 115 distinct text blobs) against the actual final package; source review and successful compilation do not confer redistribution clearance.
- Signing review template `docs/qa/nooir-ca23f00-signing-review.workflow.yml` at e36003a0 is inactive. Requires explicit owner approval, protected environment and exact accepted source/CI; retain stable certificate, package ID, updater, permissions and current test version. Do not sign, activate, publish or merge without authorization. Prior signed preview fix does not contain new backports.

### Ordered remaining work for this release

1. Retain passing exact-source Android and Windows evidence. Review ONLY the remaining relevant stability fixes in Mihon's Unreleased changelog: WebView authentication/cookie compatibility (with privacy/security review, no weakening origin/header isolation), rapid backup filename collision, reader notification/back navigation, extension-settings duplicate/error handling, tracker progress/status, cover save error. Check already included behavior and dependencies first; adopt small compatible fixes only if there is a concrete release-critical defect or owner-approved necessity. Document each decision; do not reopen feature scope or repeat passing CI. If app source changes, re-pin signing and Windows acceptance and validate affected delta before packaging.
2. Finish specific source/notice/distribution obligations for the final Windows bundle and production backend trust/lifecycle decision. Preserve the isolated marked test profile, verified backend integrity, exact source and third-party notices; never promote QA digest blindly. External Java 21 is the verified isolated route, not a finalized production requirement.
3. Prepare verified downloadable Windows test package with required source/notices; obtain explicit owner approval for candidate-only Android signing, perform signed in-place emulator upgrade. Actual user-library upgrade, legacy/modern backup restore, extension 1.4/1.6 and live tracker runtime testing remain outstanding. Preserve off-device backups; do not install debug APK over existing app or assume downgrade after migration.
4. Deliver both downloadable test builds with hashes, version and instructions for owner hands-on tests. Release only after owner acceptance and distribution review. Update final screenshots, guides and release notes against actual packages. Do not remove compatibility to follow upstream.

### Next update backlog (deferred until paired acceptance)

- Optional experimental WebGPU high-quality Android reader: upstream [#3388](https://github.com/mihonapp/mihon/pull/3388) and follow-up fixes; disabled by default initially, retain existing reader as fallback. Evaluate GPU/device compatibility, texture memory, page/zoom/RTL/dual-page/long-strip behavior, progress and crash recovery, battery/heat, and Nooir preview/panel/reader/converter regressions. WebGPU is display rendering, not automatic export-quality improvement.
- Review new decoder [#3786](https://github.com/mihonapp/mihon/pull/3786) (AVIF, JPEG XL, HEIF, JPEG 2000), native dependency size, license/ABI/security and fallback. Separate decoder integration from renderer where feasible. Evaluate converter resampling and XTC/XTCH output quality/performance independently with fixtures; no promise of improvement without measured evidence.
- Review auto-scroll/page turn, mouse-wheel/Ctrl+zoom, smooth key scrolling, theme restore and remaining compatible fixes/translations. Treat Android and Windows capabilities separately; do not assume upstream Android WebGPU directly ports to desktop.
- Always preserve legacy .tachibk restore, compatible 1.4/1.6 extensions, private signing checks, manual metadata/cover refresh and Nooir-specific features; explicitly decline incompatible upstream removals.

Reference: [Mihon Unreleased changelog](https://github.com/mihonapp/mihon/blob/main/CHANGELOG.md). Prior comparison counted 143 main-side commits versus stable pin (diverged history, not 143 missing features). Full commit-by-commit parity is not established or a release requirement. This update records priorities and observed evidence, not approval to sign or publish.


### Bounded upstream stability review and signing preflight

Reviewed source against the stable pin and relevant overlay anchors, not full upstream parity. The direct-requested excluded scanlator chapter fix (2b4b8472) is already present in the stable ReaderViewModel.loadChapterList(), including explicit addition from getUnfilteredChapterList(); preserve and exercise it with the new Unknown filter. The following remaining upstream issues are real but not demonstrated release-blocking regressions in the frozen candidate:

| Upstream item | Decision for frozen ca23f00 |
| --- | --- |
| Backup filename seconds [#4403](https://github.com/mihonapp/mihon/pull/4403) | Confirmed minute-only naming remains on pin; defer patch to next update unless paired acceptance exposes a blocker. Avoid creating same-minute backup files; preserve copies with valid .tachibk names. Future patch must recognize historical names for auto-backup retention and test same-second collisions too. |
| WebView third-party cookies e79a47ef / Chrome client hints f61a205e | Confirmed cookie setting getter on pin; retain current origin/header isolation. Defer enabling third-party cookies globally and wider client hint changes pending targeted authentication/privacy compatibility testing. |
| Standalone reader back arrow 42edc14e | Navigation UX fix; defer unless notification/deep-link acceptance fails. Excluded requested chapter selection is already supported on pin, separate from back arrow behavior. |
| Cover-save feedback d2adafaa, extension language load error 140ffd39 | Verified original false-success/missing-feedback behavior on pin; current overlay cover patch handles missing share target only. Defer narrow feedback fixes unless acceptance reveals blocker. |
| Tracker persistence 77bc46ca | Separate from existing tracker API backports; review mutable tracker model and test sync before adapting. Defer absent demonstrated regression. |
| Extension settings duplication | Changelog item still requires exact-source mapping; not claimed integrated. Verify reopening extension settings during hands-on acceptance. |

No feature/code changes in this pass; freeze remains in effect, with targeted test findings as the only reason to change candidate. Read-only Android delivery preflight [47905950616](https://github.com/toshio2011/mihon-nooir/actions/runs/47905950616), commit 745f7776, verifies exact artifact 16043124787 outer checksum and official release checksums, five variant identities and permission parity, and exercises literal prepared signing gate with positive/missing-variant/added-permission fixtures. No signing key access or executable upload. Preflight is running; do not report success until observed. Windows integrated acceptance remains passed; distribution/source obligations and explicit Android signing approval remain delivery gates.


### Delivery checkpoint — 2026-12-08

Android exact-candidate no-key preflight 47905950616 completed SUCCESS on every step; evidence 16099001644. Five APK variants, package/version/label, checksum and permission parity passed; prepared gate correctly rejected synthetic added permission and missing variant. No signing key used. Owner authorization remains required for activation of signing. The integrated Windows run 47890266792 remains passed; no application rebuild requested.

Started a narrowly scoped runtime source-material acquisition workflow at f8de3c23. Exact previously recorded Temurin JDK and build revision license blobs and AOSP NOTICE blob were independently checked against GitHub. Workflow retrieves actual pinned source archives, validates complete tracked tree blob identities and modes (fails on omitted paths or unresolved submodules), and checks AOSP signature/notice hashes. It retains source material only, no executable. It does not establish full corresponding source, generated declaration attribution, nested/native dependency obligations, final runtime correspondence, or durable publication. These still require review before Windows package delivery. Do not repeat already passed application QA. Source material acquisition is not distribution clearance.


### Runtime source and exact-package evidence reconciliation — 2026-12-08

Runtime source acquisition [47956848528](https://github.com/toshio2011/mihon-nooir/actions/runs/47956848528) passed all steps: 69,051 JDK and 154 Temurin build tracked blobs verified, plus pinned AOSP NOTICE and API signature. Source-only artifact 16121162103, outer SHA-256 `dffd0a483093eb1f859aa63dfd2805a907ed3338be5b79015efd9f32d4d54055`, expires 2027-01-07 00:47:44 UTC. The integrated package inventory was collected during Windows acceptance but raw notice bytes were not retained. Rather than repeat application builds, workflow 7241bad5 compares the exact retained current package-tree hashes against historical raw notice inventory and records matches, changed/unmatched components and runtime deltas. Prior evidence is reused only where bytes match; no license clearance inferred. Do not substitute old backend source/binary identities for the new build. No key use, app source change or binary upload. Android preflight is passed; candidate-only signing still needs explicit approval. Windows source/notice and final distribution approval remain outstanding.


### Paired delivery checkpoint — 2026-12-08

Owner authorized candidate-only test build generation in the continuation conversation. Created isolated Android signing branch `release-candidate/nooir-hub-ca23f00-signed-test-20261208`, commit 46a28f7f, pinned ca23f00, retains android-candidate-signing environment and exact previous identity/permission/upgrade gates; changed manual dispatch to branch-scoped push because connector lacks dispatch, not environment approval removal. Added exact successful no-key preflight gate. Run [47970131020](https://github.com/toshio2011/mihon-nooir/actions/runs/47970131020) failed before job steps were returned. Job 147153818730 log retrieval returned 404 BlobNotFound. One startup retry accepted by API but job 147154458121 also failed with no steps. Cause unconfirmed; inspect Actions run annotations and protected environment branch/approval configuration through owner UI. Do not bypass protections, switch keys, publish, or blindly repeat. No signed output confirmed.

Windows crosswalk [47961520884](https://github.com/toshio2011/mihon-nooir/actions/runs/47961520884) passed; independently downloaded artifact 16122319993 and verified SHA-256 631e515ff3c3fcaac644897acd4200cf8ba1bdb35d3f729c6bb5c239650c88a6. 417/423 current files match, 44/47 JARs match, 249 reusable notice records, zero changed private runtime files, removed 492 old paths including full backend JDK. The three unmatched JARs are:
- Nooir app JAR `7221453813cb7d08cd99a0637a7acbdabecff870e90d70cdb86ba179e4c51953`: exact ca23f00 plus isolated scratch patch; root MIT license blob b412e4997986a2b652eb72ab09d749973623e04a. Historical jar lacked embedded notice. Include final application source/patch and applicable notices in actual delivery.
- Transformed Skiko Windows x64 0.9.4.2 JAR `08ac81717992d3ee63700e53cad57c57451f779730b5063fe024c3a0ba21b897`: independently verified integrated evidence outer digest and exact provenance. Publisher jar SHA-256 fc6b476a4f46659f95390f4c65ad547ecafb6c10c177e0a45d5f6d1db12203ec; extracted DLL dbbc4000b2fac87041fc3b9d72cde150b7becb45c29d2086da4411b731013cc6 and ICU data 9ae98c06cbb0ea43c5cd6b5725310c008c65e46072421a1118cb88e1de9a8b92; missing/extra/changed member lists empty. Root Skiko LICENSE and NOTICE verified at tag v0.9.4.2, commit 6178234dc78389b25728d5abf4cb11d71dae8831, retained under distribution-review/skiko-0.9.4.2. Skia pin m132-a00c390e98-1; underlying native/ICU and other bundled third-party attribution still open. Historical jar had no embedded notice. Member identity is not license clearance.
- Repaired Suwayomi backend JAR `c7c6fa58e15d544f1f9e83d69114c0df80eeb791a7b3db3572c3cfe57a4b8373`: differs from historical source review backend digest 367cd587... . Native build verified matching generated source archive, but new source bytes were not retained by workflow. Final distribution requires matching actual rebuilt candidate source, notices and durable access, not reuse of the older archive as exact correspondence.

No app code changed. Remaining Windows action is to close these concrete source/notice gaps and prepare actual package with matching final source and required notices, not rerun historical QA or produce a new evidence-only cycle without a named blocker. No binary distribution or production trust change yet.

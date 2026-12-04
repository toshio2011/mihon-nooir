# Nooir Hub consolidated candidate — 2026-12-04

This branch is the single integration lineage for the owner-agreed completion plan in [LOCAL_WINDOWS_TEST_BUILD.md](../desktop/backend-repair/LOCAL_WINDOWS_TEST_BUILD.md#agreed-completion-plan--2026-12-04-single-continuation-checkpoint). It starts from the accepted Android candidate 0f19422f2f6a2f76c8e74dbccd0cfacd326b0184, which already contains the shared desktop source fbfbb2885c9a35af1298ee894642bcb0e4179856. Four backend recipe/documentation files are copied byte-for-byte from Windows checkpoint 10e7bb294880b54857b5e720c8711748cd5a0e1a. No existing app, Android, release or workflow source is changed. Prior experimental workflow histories are not merged into this lineage.

## Current state

- The existing accepted Android APK is unchanged: signed run 47254563026, artifact 15806395635. Do not re-sign it simply because the repository lineage has changed.
- The verified Windows local-build wrapper remains exact, including its frozen historical recipe and scratch desktop source pins. The desktop source in the accepted Android head is identical to the scratch baseline before the isolated QA modifications. The wrapper is not a production backend integration or a downloadable installer. Native run 47315508015 passed with external Java 21, no bundled backend JDK, isolated persistence and graceful shutdown. Evidence artifact 15832671907.
- The historical Windows QA workflows remain on their original branches; don't transplant their branch-specific guards or trigger redundant acceptance builds. Do not run a publish workflow or merge this branch into main.
- The old SDK-based diagnostic recipe is historical, not a distributable backend. Use only the source-generated verified reconstruction path for repair evaluation.
- All production trust/signing identities, package version 1.0.22, repository, existing data paths and updater contracts remain unchanged.

## Next gate

Integrate the verified repaired backend trust and lifecycle into an auditable candidate without silent trust changes; determine exact distribution obligations for generated declarations, private Compose runtime and native/shaded dependencies; then produce and verify one downloadable Windows candidate. Keep the accepted Android candidate intact unless a material Android change requires a successor. Resolve actual blockers; no new feature work, routine rebuilds or speculative packaging changes. Do not label this branch release-ready or paired-test-ready before the actual downloads and acceptance.

This is source consolidation, not runtime integration, legal clearance, signing authorization or publication.


## Integration delta — external Java selection

Tracked source commit 16fafc043ef76a69e7de395e2168757970b31332 contains the previously tested external-Java path validation (explicit isolated Windows QA selection only), with a regression check for valid, relative, missing, bundled, wrong-name and directory paths. When no override is set, legacy bundled QA and ordinary application Java selection remain unchanged. The isolated test launcher still supplies the explicit absolute Java 21 path. The reconstruction wrapper now checks out the consolidated source commit, asserts the tracked integration is present and injects only the verified test backend digest. It no longer injects executable-selection Kotlin code into scratch. The exact historical wrapper and successful native evidence remain preserved on #190. Standalone Kotlin validation of the extracted selector logic passed; the tracked combined test and final packaged integration have not run yet. Do not infer a new native acceptance pass from the historical run. No production backend pin, production data root, Android source, signing, release version or workflow changes.

Remaining gate: approve final backend provenance and production cache/trust/lifecycle transition, close outstanding distribution obligations, and verify the materially changed consolidated package once when it is deliverable. No repetitive historical QA.

## Integration delta — explicit embedded QA backend trust

Source commit 5258dc71839e44fbe953ffce67224f1e117fef77 replaces the old scratch Kotlin digest substitution with a validated Gradle build-time resource. A normal build writes official-only; a repaired-backend build must supply a lowercase 64-character SHA-256. Only explicitly isolated QA mode can consume it. Missing/malformed resources fail closed; runtime environment or adjacent provenance files cannot supply the backend digest. Production official trust/cache and ordinary library behavior remain unchanged. The wrapper passes the digest only after matching the actual runtime-tested backend bytes, runs the targeted isolation check, verifies exactly one matching resource in the packaged app JAR, and records package identity while requiring a clean source checkout. Standalone extracted Kotlin parser test passed 1 valid and 8 invalid/missing cases; Gradle resource generation and native package acceptance still pending. The old verified #190 path is retained as historical evidence; no binary upload, production migration, Android source or release changes. This is the isolated candidate trust mechanism, not production trust approval or distribution clearance. Next: finalize source/notice obligations and run the materially changed packaged candidate once for delivery, retaining ordinary data safeguards.

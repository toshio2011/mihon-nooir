# Nooir Hub delivery checkpoint (internal QA only)

Exact rebrand/native-icon checkpoint: fbfbb2885c9a35af1298ee894642bcb0e4179856 (draft #186, based on #185). Android run 46885800816 and Windows Compose run 46885801017 passed; the native icon was extracted from the packaged executable. Stable release remains MihonNooir v1.0.22. Do not install debug APKs over a stable-signed app.

The source-generated experimental backend passed Windows x64 and Linux x64 independent rebuild and synthetic migration, bounds, rollback, backup and shutdown smoke in run 47023136109. This is not external extension compatibility, byte-identical package acceptance, or redistribution clearance. Backend investigation #180 remains separate. No production trust grant or public release.

This preflight pins the rebranded debug artifact 15606582736, verifies its outer SHA-256 and inner checksums, compares all five variants against official published v1.0.22, distinguishes the old and new display labels, and exercises the permission/variant acceptance gate without keys. The inactive signing workflow is a review-only template for the exact tested rebrand checkpoint, preserving Android package identity and signer, and requires a protected owner-approved environment and explicit dispatch. Never activate or expose credentials on an unprotected branch. The same-version emulator upgrade is diagnostic only; a subsequent release needs version increment, updater metadata and real library acceptance. No APK is signed or published by this preflight.

## Verified evidence and outstanding release gates

| Gate | Status and exact evidence |
| --- | --- |
| Rebranded Android and Windows application | PASS — frozen #186 commit fbfbb2885c9a35af1298ee894642bcb0e4179856; runs [46885800816](https://github.com/toshio2011/mihon-nooir/actions/runs/46885800816) and [46885801017](https://github.com/toshio2011/mihon-nooir/actions/runs/46885801017). |
| Android no-key signing preflight | PASS — [47027226465](https://github.com/toshio2011/mihon-nooir/actions/runs/47027226465), artifact 15682166963, outer SHA-256 c1a21ed82f910781c73c16bfaec28e2349a1c55a86ed71574715ebc1b2047dbe. Five debug variants retain old package/version and permission parity; their debug signer is intentionally different. |
| Replacement backend native migration, rollback, backup and shutdown | PASS — [47023136109](https://github.com/toshio2011/mihon-nooir/actions/runs/47023136109), Windows x64/Linux x64 independent builds, isolated synthetic data only. |
| Combined rebranded Windows backend package | PASS in disposable runner — [47029225234](https://github.com/toshio2011/mihon-nooir/actions/runs/47029225234), evidence artifact 15683956980, SHA-256 91fb402a8e65d5fa5a29e717b87709d32e552c13b30bacb6bcfb49e6e5050468. Exact QA backend hash substituted in scratch; archive roundtrip, setup cancellation, install, restart, persistence and graceful shutdown. No executable artifact distributed. |
| Legacy extension JAR | PASS — [47031881503](https://github.com/toshio2011/mihon-nooir/actions/runs/47031881503), one original synthetic 1.4 extension on official/generated Windows/Linux backends; nonempty search, chapter and page manifests. Not broad extension compatibility. |
| Legacy extension APK/dex ingestion | PASS — [47100608862](https://github.com/toshio2011/mihon-nooir/actions/runs/47100608862), synthetic signed APK on official and generated Linux backends. Windows JAR tests passed. No third-party publisher or image-fetch claim. |
| Startup-order repair and latest combined Windows QA | PASS — same run, exact evidence branch commit c07974965f6638bddb6210c55c884c8893744873; three-file upstream repair, persisted progress/bookmark across restart and two normal owned child exits. |
| Matching source review archives | PASS — same run; 956 tracked files and 1,961 normalized Java input files byte-verified. Windows artifact 15716282384 SHA-256 39faf2385d374547f4cf67a7f237abedfb9d2e4e9dd326cfea1c4db2c11f90bf; Linux artifact 15714458838 SHA-256 7e42eadb4dacf7f2702424d7c378f32b4ff64a4d04bd68c7988f0ce400fdcb9a. Retention 14 days. Source-review only; not redistribution clearance. |
| Distribution source and notices | BLOCKED pending review of generated Android declarations, dependency notices, exact Java runtime corresponding source, and MPL obligations. See #180. |
| Production trust and release bundle | PENDING — no promotion of diagnostic hash, no public executable, no version bump. |
| Signed in-place upgrade | BLOCKED pending authorized owner execution. |

## Owner-controlled signing step

1. Review the inactive [signing workflow](nooir-hub-signing.workflow.yml) and [upgrade test](verify-nooir-hub-upgrade.sh). Confirm the source pin is exactly the verified #186 commit.
2. In GitHub Settings, verify a protected `android-candidate-signing` environment, required reviewers, allowed deployment ref and correctly scoped persistent signing credentials. Do not disclose credentials in chat or put them in source.
3. Install the reviewed workflow on an approved protected ref and dispatch with `SIGN-NOOIR-HUB-ISOLATED-1.0.22`. This is candidate-only, not a release. Do not bypass protection if settings or workflow dispatch are unavailable.
4. Require both the signed variant gate and Android 16 emulator in-place upgrade gate to pass. Check matching published signer, exact package, version and retained UID, with no uninstall or clear data. No physical-device install if either job fails.
5. After distribution clearance and exact final Windows package acceptance, stage paired Android/Windows test artifacts with verified checksums. Real user-library migration, Android updater UI, and real device acceptance remain separate from emulator and synthetic fixture evidence. Public release requires its own version increment, update metadata, notes, and explicit approval.

The separate evidence branch has an inherited general desktop guard failure; do not confuse it with the passing actual combined package job. No legal clearance, signing execution, real device test, or release is inferred from this checkpoint.

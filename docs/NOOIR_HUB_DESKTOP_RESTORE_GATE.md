# Desktop launch and backup restore — release gate (7 December 2026)

Owner reports corrected Android backup restore works; desktop requires manually adding extension repositories. Read-only inspection confirmed that the owner backup contains referenced sources and both legacy and modern repository metadata. No private backup, titles, source IDs, URLs, signing keys or credentials committed.

## UX contract
1. Download, extract, double-click Nooir-Hub.exe. No manual Java installation, PowerShell or JAVA_HOME for production.
2. Guide initial backend setup, then choose backup. Restore library with a separate recovery snapshot.
3. Present backup repositories directly with URL and signing identity. Require explicit approval before networking and separately before executing extension code. Never replace changed keys, infer package identity by source name, or silently install.
4. Refresh approved catalogue and offer exact source-ID matched packages as a batch. Missing sources remain in library. Show unresolved/ambiguous items; do not claim all restored.

## Current source checkpoint (unvalidated)
- Compose backup now presents missing repository records and allows approved registration, checks current backup digest and returned URL/key/legacy identity, stops batch on uncertain response, and offers catalogue refresh in-place. Existing library-only restore and extension package approval remain.
- Native test launcher prefers a separately supplied sibling backend-runtime/bin/java.exe, rejects other package-local executables and retains installed Java fallback. App's existing external-Java check rejects Java within the actual inner app image; sibling runtime is outside it.
- Legacy catalogue source IDs may be absent before installation; exact matching on legacy repo records still needs real-server proof. Existing local index evidence is a possible compatibility path, not complete automatic recovery. Modern repository canonicalization/key mismatch requires review; never bypass trust.
- No private backup in CI. Use synthetic multi-repository backup fixture, approved mock metadata and synthetic signed source IDs. Test missing repo import, changed key, ambiguous source, cancel, unsupported legacy/modern mappings, refreshed catalogue and full restore/reading progress.

## Bundled runtime delivery
- Package pinned Windows x64 Eclipse Temurin Java 21 JDK as sibling backend-runtime/ (not inside application image). Prefer exact 21.0.13.1+2-LTS distribution already associated with accepted runtime-source materials. Verify full binary provenance, release metadata and corresponding OpenJDK source / Temurin build revision. Retain distribution legal/ notices and source/build materials; review recipient inventory before upload. Do not reuse the current external-Java evidence as proof of bundled runtime.
- Verify no-JAVA_HOME/no-Java-PATH double-click on clean Windows, automatic bundled runtime, actual verified backend setup/cancel, no unrelated process ownership, real library/extension restore, restart persistence and normal shutdown. Preserve isolated test data; production updater and normal library migration separately gated.
- The accepted 47736794190 double-click test ZIP remains unchanged (external Java). Rebuild desktop application only after focused compile and recovery tests pass, then assemble new bundled-runtime candidate and verify exact output. Do not publish a release or alter Android signer/format based on this change.

## Owner follow-up: reader chapter transitions and smaller package
- Owner reports bundled restore candidate looks good, requests next chapter without leaving reader and smaller download. Source-order verified against pinned Suwayomi Chapter.kt (oldest first by ascending sourceOrder). Reader now navigates within the same session from chapter buttons, page-step boundary, fullscreen and continuous end footer; preferences retained across chapters. Explicit progress-save/conflict rules unchanged. Test both forward and backward and all reader modes on the actual Windows candidate; source tests alone are not GUI acceptance.
- Replace the publisher's full JDK ZIP (205,447,663 bytes) with matching official Temurin JRE ZIP (49,108,427 bytes, SHA-256 e15ee1e54a5a3b38027a09cedfa87bc3348d7dd3ce50866dd3d9671d7fffc6c1). Verify exact archive/member bytes, release provenance, legal notices, matching corresponding source and backend lifecycle without system Java; retain source materials in QA package. This is a projected saving, not final measured package size. Shared runtime and separate compliant source downloads are subsequent optimizations, not a reason to risk the accepted package. Preserve 47746709342 candidate intact.

- Owner UX follow-up: desktop-only contextual guide links beside formats, panels, orientation, rendering, live/finished preview, devices, firmware, PDF, web, transfer, queue, and restore. Fixed candidate-doc destinations; switch to stable release documentation ref before public release. Android inline help unchanged. Verify native layout and each guide link before acceptance.

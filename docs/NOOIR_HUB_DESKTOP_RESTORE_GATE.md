# Desktop launch and backup restore — release gate (7 December 2026)

Owner reports corrected Android backup restore works; desktop requires manually adding extension repositories. Read-only inspection of owner's backup verified 22 manga records, 6 categories, 9 referenced source IDs and 6 repository records (5 legacy repo.json, 1 modern index.pb). No private backup, titles, source IDs, URLs, signing keys or credentials committed.

## UX contract
1. Download, extract, double-click Nooir-Hub.exe. No manual Java installation, PowerShell or JAVA_HOME for production.
2. Guide initial backend setup, then choose backup. Restore library with a separate recovery snapshot.
3. Present backup repositories directly with URL and signing identity. Require explicit approval before networking and separately before executing extension code. Never replace changed keys, infer package identity by source name, or silently install.
4. Refresh approved catalogue and offer exact source-ID matched packages as a batch. Missing sources remain in library. Show unresolved/ambiguous items; do not claim all restored.

## Current source checkpoint (unvalidated)
- Compose backup now presents missing repository records and allows approved registration, checks current backup digest and returned URL/key/legacy identity, stops batch on uncertain response, and offers catalogue refresh in-place. Existing library-only restore and extension package approval remain.
- Native test launcher prefers a separately supplied sibling backend-runtime/bin/java.exe, rejects other package-local executables and retains installed Java fallback. App's existing external-Java check rejects Java within the actual inner app image; sibling runtime is outside it.
- Legacy catalogue source IDs may be absent before installation; exact matching on the five legacy repo records still needs real-server proof. Existing local index evidence is a possible compatibility path, not complete automatic recovery. Modern repository canonicalization/key mismatch requires review; never bypass trust.
- No private backup in CI. Use synthetic multi-repository backup fixture, approved mock metadata and synthetic signed source IDs. Test missing repo import, changed key, ambiguous source, cancel, unsupported legacy/modern mappings, refreshed catalogue and full restore/reading progress.

## Bundled runtime delivery
- Package pinned Windows x64 Eclipse Temurin Java 21 JDK as sibling backend-runtime/ (not inside application image). Prefer exact 21.0.13.1+2-LTS distribution already associated with accepted runtime-source materials. Verify full binary provenance, release metadata and corresponding OpenJDK source / Temurin build revision. Retain distribution legal/ notices and source/build materials; review recipient inventory before upload. Do not reuse the current external-Java evidence as proof of bundled runtime.
- Verify no-JAVA_HOME/no-Java-PATH double-click on clean Windows, automatic bundled runtime, actual verified backend setup/cancel, no unrelated process ownership, real library/extension restore, restart persistence and normal shutdown. Preserve isolated test data; production updater and normal library migration separately gated.
- The accepted 47736794190 double-click test ZIP remains unchanged (external Java). Rebuild desktop application only after focused compile and recovery tests pass, then assemble new bundled-runtime candidate and verify exact output. Do not publish a release or alter Android signer/format based on this change.

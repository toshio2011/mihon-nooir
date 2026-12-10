# Extension compatibility audit — 2026-12-09 checkpoint

Internal engineering evidence; **not** a list of recommended/trusted repositories. Do not install APKs solely because a catalog parses. No APKs or source-site requests were made for this inventory. Keep current stable fixes ahead of experimental API expansion.

## Source pins and verified behavior

- Android baseline: [Mihon v0.21.3 (feadad5e)](https://github.com/mihonapp/mihon/blob/feadad5e1e2bf638be6e2ca317d11657b09d4596/app/src/main/java/eu/kanade/tachiyomi/extension/util/ExtensionLoader.kt) accepts exactly 1.4 and 1.6; reads extensionLib manifest metadata or version-name fallback, rejects unsigned/untrusted packages and verifies signer identity for updates. Nooir overlay explicitly preserves library support. 1.5 is not accepted by baseline; do not widen without ABI/fixture evidence.
- [Mihon preview r8302](https://github.com/mihonapp/mihon-preview/releases/tag/r8302) source [db0da613d loader](https://github.com/mihonapp/mihon/blob/db0da613d/app/src/main/java/eu/kanade/tachiyomi/extension/util/ExtensionLoader.kt) accepts only 1.6. **Do not backport this breaking legacy change**.
- [TachiyomiX API/schema c49ed358](https://github.com/mihonapp/tachiyomix/blob/c49ed3584f1f48fc6dfd03efe5e36b868476a0ed/index/index.proto): explicit API strings include prerelease forms (e.g. 1.7pr1). This is not evidence that the host runs such versions. Baseline modern catalog model calls extensionLib.toDouble(); test prerelease strings in separate workstream; don't relax loader.
- [Pinned Suwayomi 2.4.2366 PackageTools](https://github.com/Suwayomi/Suwayomi-Server/blob/40bc5da57820324ed0ae724cbbc020cc4673b594/server/src/main/kotlin/suwayomi/tachidesk/manga/impl/util/PackageTools.kt) declares range 1.3–1.6. [Latest stable 2.4.2373](https://github.com/Suwayomi/Suwayomi-Server/blob/9f8cc818b5df6d0e7e10e0de415903635d2c04de/server/src/main/kotlin/suwayomi/tachidesk/manga/impl/util/PackageTools.kt) declares same range. Neither range proves ABI/runtime compatibility. Prior native synthetic 1.4 fixture executed on official and repaired JAR; no general third-party source claim.
- [Mihon stable store service](https://github.com/mihonapp/mihon/blob/feadad5e1e2bf638be6e2ca317d11657b09d4596/data/src/main/java/mihon/data/extension/service/ExtensionStoreService.kt) and [Suwayomi pinned service](https://github.com/Suwayomi/Suwayomi-Server/blob/40bc5da57820324ed0ae724cbbc020cc4673b594/server/src/main/kotlin/suwayomi/tachidesk/manga/impl/extension/ExtensionStoreService.kt) handle legacy /index.min.json → /repo.json (meta.signingKeyFingerprint; index_v2 redirects), modern object JSON, protobuf and external lists. Array JSON at /index.json is not accepted directly as a legacy store by this code. Do not infer compatibility from file suffix alone.
- Nooir Windows ComposeExtensions + DesktopBackupTransport require explicit user consent, reread cached catalog/store identity and exact version, check installed source IDs, stop on uncertainty. Multiple stores supported by backend queries; duplicate pkg listing rejected by Nooir. Standalone APK/JAR install/update/remove exists in upstream backend, native Nooir UI parity is **not yet established**.
- **Security investigation**: PackageTools extracts signer certificates from APK v1 metadata; upstream comments out v2 signer extraction (apk-parser issue 72). Need verify cryptographic verification, signer-to-approved-store binding, rollback and tampered/unsigned/wrong-signer rejection *before* making claims or adding standalone install paths. Nooir's post-install catalog comparison is not equivalent to verification of APK bytes before executing code. Do not automatically trust or execute any discovered extension. Distinguish repository-provided identity metadata from independent signer trust.

## Initial observed catalogs (not endorsement)

Exact snapshot: [run 48216177746](https://github.com/toshio2011/mihon-nooir/actions/runs/48216177746), [artifact 16243705365](https://github.com/toshio2011/mihon-nooir/actions/runs/48216177746/artifacts/16243705365), ZIP SHA-256 ba205f36bd374cd1bb914fb298652f13594e37be8a5468c43dac2cba25419900. Script/config in tools/extension-audit. Full JSON carries verified URLs, pinned catalog commit, hashes, language codes, API version histogram, signing metadata presence, per-index counts and overlaps. 2,212 distinct package names / 3,891 nonzero source IDs across **selected** catalogs only; not runtime counts. All 15 GitHub repositories exist, one archived. Snapshot can change. No APKs downloaded or installed. Every third-party runtime row is UNTESTED on both platforms.

| Repository | Index observation | Packages | Nonzero IDs | API labels | Runtime A/W |
|---|---|---:|---:|---|---|
| keiyoushi/extensions | advertised PB gzip; legacy 2 vs modern 1726 | 1726 | 2834 | 1.6 | UNTESTED |
| yuzono/tachiyomi-extensions | separate yuzono/manga-repo; advertised PB unavailable in audit, alternate legacy only; inconsistent counts | 2 | 1 | 1.4 | UNTESTED |
| Nyora-Manga/nyora-mihon | legacy JSON, no source IDs declared; Kotatsu engine bundled (publisher claim) | 2 | unknown | 1.6 | UNTESTED |
| manti-X/extensions | advertised gzip PB | 11 | 19 | 1.6 | UNTESTED |
| FelipeGFA/extensoes | advertised legacy 2; modern PB/JSON 1383 via repo.json index_v2; reconcile before counting | 2 | 1 | 1.4 (selected) | UNTESTED |
| LittleSurvival/copymanga-copy20 | legacy JSON | 5 | 5 | 1.6 | UNTESTED |
| wdchocopie/mihon-extensions | repo.json advertises modern PB; alternate list parsed | 2 | 5 | 1.6 | UNTESTED |
| codegeasse1/codegeasse-mihon-extension | advertised array index.json; index.min.json also exists; direct legacy index.json unsupported by current service | 89 | 89 | 1.4 | UNTESTED |
| WizardOfXerox/WOX-Tadami-Extensions | manga subcatalog only; not anime | 1164 | 1787 | 1.4/1.6 | UNTESTED |
| g-Clef-Cannon/mihon-extensions | legacy JSON; last push 2025-11-17 | 1 | 1 | 1.4 | UNTESTED |
| Kareadita/tach-extension | legacy JSON; self-hosted Kavita | 1 | 3 | 1.6 | UNTESTED |
| Suwayomi/tachiyomi-extension | advertised gzip PB; self-hosted | 1 | 1 | 1.6 | UNTESTED |
| AfanJurl/mihon-full-repo | legacy JSON; repo.json not found; differing alternate count 84; API inferred from version string, not manifest | 79 | 79 | 1 (unverified) | UNTESTED |
| MiguelMA3/mihon-extensions | filtered fork, legacy JSON | 1207 | 1979 | 1.4 | UNTESTED |
| kitsumed/mihonyomi-extensions | **archived** 2024-08-29; Komga self-hosted | 1 | 3 | 1.4 | UNTESTED |

Overlapping package/source IDs are potential conflicts, not proof of malicious packages or different content. Verify exact package signer/version/source ownership for each conflict. Don't sum catalogs. Metadata snapshot records selected advertised path vs alternative explicitly; repo.json redirect traversal, all format parity, independent trust, all actual source operations remain open.

## Updated entrypoint snapshot (supersedes first selected counts)

[Run 48216792556](https://github.com/toshio2011/mihon-nooir/actions/runs/48216792556), [artifact 16243157161](https://github.com/toshio2011/mihon-nooir/actions/runs/48216792556/artifacts/16243157161), SHA-256 5c76ceefd792d45a48fac5474cee3ffb2fe1175008bdb89ea45734465da231b6. All 15 associated catalogs parse; **12/15 advertised metadata routes parse**, 3 need review (Yuzono PB 404, Codegeasse legacy array index.json requires index.min.json, AfanJurl missing adjacent repo.json). This is independent metadata parsing, not actual app integration or security validation. Selected catalogs now contain 2,251 unique declared package names and 4,010 nonzero source IDs (including alternative catalogs for the three unresolved routes); do not sum counts or claim runtime compatibility. FelipeGFA legacy entrypoint resolves via index_v2 to modern PB with 1,383 packages, 2,406 IDs (985 API 1.6, 398 API 1.4); wdchocopie repo.json resolves to modern PB (2 packages, 5 IDs). Retain initial snapshot as history, use this updated artifact for latest data. Archive status, languages, verified URLs, counts, exact hashes and per-store overlaps are in JSON. No APKs fetched.

## Additional engine review and security checkpoints

- Suwayomi development head [4081b05](https://github.com/Suwayomi/Suwayomi-Server/blob/4081b05f02456ec099c85127dfa5253e968d48a7/server/src/main/kotlin/suwayomi/tachidesk/manga/impl/util/PackageTools.kt) retains the 1.3–1.6 range and the commented-out v2 signer extraction. No justification for a backend replacement.
- [Pinned ExtensionsList.updateExtensionDatabase](https://github.com/Suwayomi/Suwayomi-Server/blob/40bc5da57820324ed0ae724cbbc020cc4673b594/server/src/main/kotlin/suwayomi/tachidesk/manga/impl/extension/ExtensionsList.kt#L94-L174) collapses duplicate packages by highest versionCode and rewrites an installed row's store/URLs; this is a concrete cross-repository ambiguity. Nooir's current duplicate guard sees the already-collapsed catalog, not all contenders. Verify wrong-signer/higher-version fixture, installed-store retention and explicit conflict handling; no automated repository addition or update expansion.
- [Pinned Extension.installExtension](https://github.com/Suwayomi/Suwayomi-Server/blob/40bc5da57820324ed0ae724cbbc020cc4673b594/server/src/main/kotlin/suwayomi/tachidesk/manga/impl/extension/Extension.kt#L368-L495) checks manifest/version and prepares/loads the JAR; this reviewed path does not show a cryptographic APK verification or approved-store signer comparison before loading. Treat actual signature verification as unproven; audit full call chain and add negative fixtures before changing policy or claiming secure Windows parity. Do not weaken Android signature enforcement or bypass existing review.
- Current Keiyoushi [Komga implementation](https://github.com/keiyoushi/extensions-source/blob/main/src/all/komga/src/eu/kanade/tachiyomi/extension/all/komga/Komga.kt) observed blob 362768df1e724eb403d39778b6b52df681dcd6ee imports SharedPreferences, Handler/Looper, Toast, AndroidX preference API, ConfigurableSource, UnmeteredSource, and Keiyoushi runtime helpers. This is materially different from archived kitsumed/Komga; validate API shims, preferences, auth, local server endpoints before marking support. Canonical Komga server repo is gotson/komga. Kavita and Suwayomi standalone extension publishers already in matrix. KotatsuApp/kotatsu-parsers is archived, so inspect Nyora's actual fork/source pin and packaged dependencies; publisher's dynamic enumeration claim is not a count of working sources.
- Read-only audit parser now traces repo.json index_v2 redirects with bounded hops and restricts authenticated API access. Exact publisher URL spellings corrected. Review latest snapshot, do not treat prior metadata alternatives as confirmed entrypoint success.

## Current targeted regression runs

- [Windows exact clean candidate regression 48216478433](https://github.com/toshio2011/mihon-nooir/actions/runs/48216478433), in progress at checkpoint. Includes reader decoder call-site audit.
- [Android oversized spread + existing preview instrumentation 48216666553](https://github.com/toshio2011/mihon-nooir/actions/runs/48216666553), in progress at checkpoint after fixing YAML syntax. Test synthesizes 6900x4913 grayscale PNG via streamed scanlines; no original manga in repository. Both 1/2-bit rendering, preview/export equivalence and unchanged input tested. Effective Android loader API list emitted during overlay build. No release secrets or production changes.

## Prioritized runtime matrix

Each row must use exact package version/digest, reviewed signer, test endpoint and run ID. Per operation mark PASS / PARTIAL / INCOMPATIBLE / BROKEN UPSTREAM / UNTESTED. Failures attributed to network/server/auth vs ABI vs Nooir behavior separately.

| Representative | Android | Windows | Purpose |
|---|---|---|---|
| Synthetic legacy 1.4 extension | UNTESTED runtime this pass | prior synthetic source executed; retest full lifecycle | legacy recovery and no drops |
| Synthetic API 1.5 | UNTESTED (baseline rejects) | UNTESTED (range permits) | test actual ABI before enabling |
| Synthetic 1.6 | UNTESTED | UNTESTED | modern API and metadata |
| Komga / Kavita / Suwayomi self-hosted | UNTESTED | UNTESTED | authorized local fixture, auth/cookies/search/download |
| Nyora (Kotatsu parser engine) | UNTESTED | UNTESTED | review dependencies, Android native API, source enumeration, preferences/WebView |
| Regional catalogs and standalone developer packages | UNTESTED | UNTESTED | only reviewed packages with authorized content; exclude unsupported media |

## Stable release track (separate)

- Windows synthetic exact oversized image regression passed [48214056915](https://github.com/toshio2011/mihon-nooir/actions/runs/48214056915). Clean release candidate [fc8c3535](https://github.com/toshio2011/mihon-nooir/commit/fc8c3535e2b17476376970236bc6fbcaa32cb864) based on ca23f00, only desktop/cli/NooirDesktopCli.kt changed. The previously passing portable EXE predates this fix; final delivery must pin and validate new candidate, not reuse old binary. Distribution clearance remains unresolved.
- AndroidPageSource samples until longest edge <=4500 (source reviewed), so reported 6900x4913 should sample by 2. No Android production changes necessary on current evidence; instrumented test and physical acceptance pending.
- Existing Android signed candidate looks good in owner smoke; not all conversion/backup/transfer cases verified. Preserve signing/version/backup compatibility.
- Do not merge experimental changes or expand stable scope just because a catalog has many packages.

## Persistent checklist

- [x] Enumerate 15 candidate repos and advertised catalog paths.
- [x] Run bounded metadata inventory, gzip PB, JSON and int64 source ID parsing, duplicate counts.
- [x] Inspect pinned baseline/current stable, preview library version decisions and source schema.
- [x] Follow verified repo.json index_v2 redirects, compare canonical publisher metadata; 12 routes parsed, three need review.
- [ ] Expand standalone/regional discovery; inspect actual extension source revisions and test representative implementations (Komga source inspected).
- [ ] Audit effective Android overlay and full pinned/current Suwayomi extension lifecycle including pre-execution cryptographic validation.
- [ ] Synthetic 1.4/1.5/1.6 and signed/unsigned/wrong-signer/tampered/duplicate/repo key-change negative cases.
- [ ] Android/Windows approved self-hosted runtime matrix; use synthetic/authorized content only.
- [ ] Fix confirmed low-risk issues; experimental changes separate; no second backend.
- [ ] Regression: reading, offline/download, bookmarks, progress, chapter ordering, backup, XTC/XTCH/CBZ/EPUB, oversized CBZ preview and export.
- [ ] Update guides after verified behaviors; stable binary gate separate, no third-party APK bundled.


## 2026-12-10 unified acceptance checkpoint (supersedes earlier synthetic runtime status)

Exact unified source [fb7ce0f8](https://github.com/toshio2011/mihon-nooir/commit/fb7ce0f88252cd4202964f26079603d6e88767b7), [backend real-server run 48510141224](https://github.com/toshio2011/mihon-nooir/actions/runs/48510141224), [desktop run 48510141085](https://github.com/toshio2011/mihon-nooir/actions/runs/48510141085). Both passed. This is synthetic/authorized localhost acceptance, not third-party extension certification. No production backend trust pin or Android loader change.

| Operation | JVM backend + native desktop transport |
|---|---|
| Signed synthetic 1.6.1 APK initial install | PASS; retained exact APK digest, verified signer, installed JAR identity |
| Unsigned install | PASS rejection before source registration |
| Source discovery and manga/chapter/image path | PASS for synthetic fixture |
| Chapter download and CBZ export | PASS |
| Catalog refresh and newer version discovery | PASS |
| Reviewed 1.6.1 to 1.6.2 APK upgrade | PASS through actual desktop transport |
| Changed reviewed digest / unsigned / wrong-signer / tampered target / stale replay | PASS rejection |
| Existing library, notes, downloaded chapter flags and restart | PASS |
| Prior JAR retention | PASS; not equivalent to automatic rollback |
| Same-repository continuity / ambiguity | PASS policy-level tests; actual multi-repository race acceptance open |
| Standalone raw JAR and legacy unknown signer | PARTIAL: first-install compatibility retained; no cryptographic APK provenance, reviewed update unavailable |
| Native WebView cookies / rendering / credentials | UNTESTED actual engine; protocol synthetic tests passed [48509540044](https://github.com/toshio2011/mihon-nooir/actions/runs/48509540044) |
| Android 1.4/1.6 and Windows 1.3–1.6 ranges | Source-declared, not blanket runtime proof |

The catalog inventory remains 2,251 unique packages / 4,010 IDs across 15 catalogs with 12/15 advertised routes parsing. None of the third-party runtime rows is promoted to PASS based on the synthetic fixture. Release gating: no automatic retries or unreviewed upgrade fallback, preserve legacy formats, separately resolve raw-JAR first-install trust, authenticated repository association, rollback and concurrent source use. WebView backend resource admission and cookie lifecycle require actual acceptance. Final packaging workflow is in [PR #208](https://github.com/toshio2011/mihon-nooir/pull/208); its exact build still needs validation.

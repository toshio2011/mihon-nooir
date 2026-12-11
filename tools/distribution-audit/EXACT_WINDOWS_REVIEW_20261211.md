# Exact unified Windows distribution review — 2026-12-11

## Accepted evidence

[Workflow 48696773735](https://github.com/toshio2011/mihon-nooir/actions/runs/48696773735), Windows job 149685863968, passed. Linux backend compilation failed with Maven Central HTTP 429. Android build and panel ZIP passed at 062040ea1de7c885caf7399057d4baa362c43b18. Do not interpret the aggregate workflow as green.

[Evidence ZIP 16479493813](https://github.com/toshio2011/mihon-nooir/actions/runs/48696773735/artifacts/16479493813) was downloaded and its actual bytes matched SHA-256 `8ff1edda4cdef7a4247c7111ddabc6e3a20397bf39cdaf0e4470e34e1410f7b6`. Expires 2027-01-10 02:28:08 UTC. This ZIP contains review materials only, no installable executable.

- PR head: `062040ea1de7c885caf7399057d4baa362c43b18`.
- Actual checked-out application merge commit: `8b1efb084932194998e95a587d4675822c0865d5` (parents 9e795ee711b5d7c3d25a7a165df2782102673da5 and 062040ea1de7c885caf7399057d4baa362c43b18). Preserve merge identity, not only head SHA.
- Upstream backend: `40bc5da57820324ed0ae724cbbc020cc4673b594`.
- Accepted backend SHA-256: `24499381f16c19fb588faecf922f4c62b65ce56f3ccdbe20a008fc976b189f02` (180,375,916 bytes), matches inventory.
- Generated Android stub SHA-256: `2743be4f4c9ba50f8c86ccc0769e5be5246542488b34e6085a2574ca8ac303e3`.
- 911 package files totaling 752,789,782 bytes; 49 archives, 220 native files, 487 notice files, 2 runtime release files.
- 450 selected archive member occurrences: 228 Maven metadata, 149 notices, 71 native members, 2 nested archives.
- 343 distinct extracted notice/metadata blobs; all extracted blob SHA-256 names verified against original bytes.
- Modified backend patch and three newly introduced source files captured; scratch app digest patch, dependency graphs, original root licenses and persistence proof included.

## Narrowed review

The full bundled backend Java release file confirms Eclipse Adoptium Temurin 21.0.13.1+2 x64, Windows, source revision prefix 8799347eca78 and build revision 8d9fd6fa96e5066571a13823b07c2934e5958d8b. Match to the exact [JDK source](https://github.com/adoptium/jdk21u/tree/8799347eca78943c35c07c3b1842df37f0467f11) and [build source](https://github.com/adoptium/temurin-build/tree/8d9fd6fa96e5066571a13823b07c2934e5958d8b). The Compose runtime release file confirms 21.0.13.1 but lacks vendor/build source metadata; independently establish its creation from the same JDK. Both runtime legal trees were inventoried.

1,632 review rows consist of 1,630 duplicate ZIP entries (1,520 distinct names) and exactly two nested archives, both inside the backend JAR: `dorkbox/systemTray/gnomeShell/appindicator.zip` and `org/h2/util/data.zip`. These rows are not 1,632 separate license violations. The inventory reads each ZIP occurrence by ZipInfo, preserving different notice bytes even for identical filenames. 42 selected-member groups repeat, 34 have different hashes; for example the 10 root LICENSE occurrences have 10 different hashes. Preserve these distinct notices in a recipient-facing bundle and reconcile shaded components; duplicate executable classes also require provenance review. Obtain nested member listings and original notices from the next exact build. Do not simply drop or overwrite duplicate names.

The SDK generator downloads API 30 public android.jar at Android SDK repository commit 6cd31be5e4e25901aadf838120d71a79b46d9add, removes overlapping classes and incorporates regenerated stubs. The pinned NOTICE and Android.bp are not yet verified; public browser retrieval of those exact Gitiles paths failed. A lightweight metadata-only job will fetch those exact pinned text files. This is not clearance and does not copy the SDK binary. Compare the generated stub to an independently source-generated, appropriately licensed equivalent if necessary, and test any change separately.

The app root license in evidence is MIT; preserve all applicable upstream and dependency notices rather than treating the root license as covering everything. MPL-covered modified backend source and matching build materials must remain available to recipients. Final distribution status: INVENTORIED_NOT_CLEARED. No executable retained by this workflow; no production trust change or public release authorized.


## Exact pinned SDK notice retrieved

[Metadata workflow 48703407400](https://github.com/toshio2011/mihon-nooir/actions/runs/48703407400) passed. [Artifact 16483225772](https://github.com/toshio2011/mihon-nooir/actions/runs/48703407400/artifacts/16483225772), outer SHA-256 verified `9d551f998679b4aea3b0f78d46e4a237e8459044229d62c7d6182c3c852ec819`. The pinned root NOTICE is the April 10, 2009 Android SDK agreement. Sections 3.1 and 3.3 restrict SDK use and redistribution; section 3.4 separately defers to applicable open-source licenses. This does not establish whether the exact embedded stub class bytes qualify for the exception. The old pinned Android.bp enumerates public APIs but has no explicit license stanza. No clearance for the prebuilt path. The alternative uses previously exercised public AOSP API signature, pinned Metalava generation and normalized Java source, no original SDK class bytes. A separate Windows QA job checks the full unified backend build with that generated input; it is not a production change. Runtime, generated-source licensing and dependency review remain mandatory. Previous class-name metadata artifact 15560562217 is used only after exact archive hash validation; no SDK binary is extracted.


## Pinned AOSP source notice

The exact source tree used for the alternative has been independently retrieved from the AOSP GitHub mirror at [frameworks/base 34a1b9c](https://github.com/aosp-mirror/platform_frameworks_base/tree/34a1b9c951c38537ab96b69bc308f6e0884823f5). The root tree contains `MODULE_LICENSE_APACHE2` (empty blob e69de29bb2d1d6434b8b29ae775ad8c2e48c5391) and the full 18,182-byte `NOTICE` (blob 4e699635e0418df49ba5b11631d001ad6a641ca6). The public API declaration input `api/current.txt` has Git blob 952ccdad992c74836a95e402ca88c77a64d87aad; the generator independently validates the exact file SHA-256. These are direct source-provenance records, not the restrictive prebuilt SDK NOTICE. The upstream NOTICE is preserved alongside this review. Preserve Apache 2.0 license text, applicable notices and modification attribution with generated source and build materials. Third-party portions and generator dependencies still require independent review; root marker is not blanket clearance.

The dedicated generated-stub job [48704309932](https://github.com/toshio2011/mihon-nooir/actions/runs/48704309932) passed the source-generation and javac stages sufficiently to enter full backend compilation. No runtime or distribution acceptance claimed. Its generated input must be validated against the actual unified backend before packaging.

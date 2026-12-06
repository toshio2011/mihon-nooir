# Desktop integration candidate — 26 November 2026

> **Historical checkpoint:** November integration history is retained below. For December, [test delivery](../docs/NOOIR_HUB_TESTING.md) and [release readiness](../docs/NOOIR_HUB_RELEASE_READINESS.md) are authoritative. The actual retained Windows candidate passed isolated native acceptance; production upgrade remains separate.

This isolated candidate combines backup and extension recovery through PR #143, verified live public web acceptance from PR #133, and the 19 actual desktop guide images from PR #139. Android production source, firmware, signing and release publication remain unchanged. This branch is not the previously verified November 25 candidate.

## Prior evidence (not exact combined-commit acceptance)

- Integrated original candidate: run 45572700921, all eight jobs passed.
- Live web acceptance: run 45573117372, public-domain EPUB and one public Wattpad chapter with cover and synopsis.
- Native real-server backup round trip: run 45650969283, all eight passed; chapter flags, page/history record counts, missing signed source ID, recovery copy and repeated import.
- Explicit desktop server reading-position save: run 45734689592, all eight passed; real pinned server backup includes updated position, known rewind refused.
- Approved extension recovery: run 45739874517, all eight passed; synthetic localhost installation contract only.
- Legacy repository index fallback: run 45742544467, all eight jobs passed.
- Documentation: 19 actual embedded desktop screenshots, prior candidate, verified paths. Android PR #140 independently contains 18 actual release-source captures. No final signed Android screenshot claim.

- Integrated candidate run 45743444964: eight desktop jobs passed; live web skipped by branch gate.
- Backup GUI run 45744401559: eight desktop jobs passed, live web skipped; real GUI inspection and explicit progress save tested at three Windows scales.

## Release gates

1. Exact combined commit must pass all native and live-web jobs and preserve the frozen Android source guard.
2. Verify fresh GUI captures, including Backup & Restore and progress save controls; remaining PDF, batch, transfer and installation screenshots.
3. Test actual third-party extension recovery on an isolated server and physical Android restore of a desktop-generated backup. Verify category membership/order, exact page values, history and duplicate handling. No automatic missing-repository registration; modern index recovery remains open.
4. Test physical readers and platforms, actual Linux package-manager upgrade, unsigned distribution and macOS signing/notarization. Windows ARM64 portable only.
5. Review final guides, artifact names/checksums, user-state retention and obtain release approval.

No artifacts published as stable desktop releases. Android v1.0.20 remains untouched.

The final-acceptance branch explicitly opts in to the existing fixed-URL live web acceptance test; the fork and release restrictions remain unchanged. New screenshot assets will be added separately. Physical Android restore, real third-party extension recovery and distribution acceptance remain open.

## 26 November final acceptance follow-up

Run 45747976811: eight jobs passed, including actual public Wattpad cover/synopsis and real Windows server backup; Intel Mac failed on the second synthetic restore terminal-state assertion (line 131). The Mac GUI itself passed. No root cause proven from the original logs. Keep the assertion strict, record first/repeat ticket IDs and terminal state, and print a bounded isolated synthetic server log on failure. Do not retry a restore mutation or claim that this is fixed until exact-head CI passes. Physical migration and real extension recovery still outstanding.

## Verified checkpoint and Android docs merge

Run 45750076207 completed with all nine desktop jobs successful, including Intel Mac repeated restore and live public web acceptance. The earlier intermittent Intel Mac failure has not been conclusively diagnosed; diagnostic logging and strict assertions remain. Android visual guide PR #140 merged into main at 9b0be79fb715798fdbb07be64b363750cea2a120 (38 documentation-only paths). This candidate includes those exact docs blobs and updates only the strict guard's integration base; the frozen release-source guard and desktop allowlist remain unchanged. Exact new-head CI is required. Physical Android restore, actual third-party extension installation, signing/notarization and physical device acceptance remain outstanding.

## 30 November combined acceptance checkpoint

- Native desktop run [46282219245](https://github.com/toshio2011/mihon-nooir/actions/runs/46282219245): all nine jobs passed on 476d037, including strict frozen Android snapshot, real Suwayomi, live public web, Windows app image and the native platform matrix.
- Packaged Compose Windows run [46282576793](https://github.com/toshio2011/mihon-nooir/actions/runs/46282576793): actual extracted EXE visible window, synthetic library and cover requests, normal close. Package artifact 15318569380; native launcher evidence 15319555027.
- Expanded real GUI captures [46283021044](https://github.com/toshio2011/mihon-nooir/actions/runs/46283021044): Web to EPUB editor, empty Activity Queue and initial Backup & restore dialog visually inspected. Artifact 15318189975. Android job on that separate screenshot branch failed retrieving a Kotlin Gradle dependency, not a demonstrated Android code regression.
- Integrated desktop-only changes into PR #158. Original Android source remains pinned. Exact combined-head validation, real extension recovery and physical backup/device tests still open. No release publication.

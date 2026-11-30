# Stable Mihon upstream backports — 30 November 2026

Baseline: Mihon v0.21.3, feadad5e1e2bf638be6e2ca317d11657b09d4596. No pin change, database migration, signing change, or removal of legacy backup/extension support.

## Adapted fixes

- [Download cancellation](https://github.com/mihonapp/mihon/commit/e1f0f8f10e174305c5cfaa71405b29b6c7117510)
- [Prioritize selected page](https://github.com/mihonapp/mihon/commit/a7674290f7b5fd5512cc7850b8d2d80641f01483)
- [Active chapter preloading](https://github.com/mihonapp/mihon/commit/d967fe5dcca9d7af1c06e92494721e7d9970c366)
- [Unique list keys](https://github.com/mihonapp/mihon/commit/e373188ca925b31d1cfe75d2a5697fab96ea135c)
- [Missing activity targets](https://github.com/mihonapp/mihon/commit/ad4e9ed0163ecf49a6d7e5be66393d1c09b29c24): compatible sharing, file picking, browser, settings and extension settings paths. No WebGPU-only path exists on the pin. Nooir's custom verified self-updater and private extension installer remain authoritative.
- [Empty wheel picker](https://github.com/mihonapp/mihon/commit/0cbc0f1713dd64ef542cc9f2f7dbd6c7cca86c2f)
- [Source WebView user agent](https://github.com/mihonapp/mihon/commit/32c9e5bd5e6934811a2b0556676bf70e6433f282)

A sequential source-anchor check against the pinned upstream files matched all 87 replacement anchors across 34 files. This is not a Kotlin build or runtime test.

## Release gates

- Android FOSS compilation and existing instrumentation/smoke tests.
- Rapid page jumps and cancellation, resume at saved page, chapter transition and adjacent preloading.
- Duplicate list identities, empty wheel picker, source UA, missing file picker or share target.
- Restore legacy .tachibk and modern backup copies; verify library, categories, progress, bookmarks and extension restoration with per-extension failure handling. Preserve original backups.
- Verify modern and compatible legacy extensions; never weaken private extension signature checks.
- Retest local/web conversion, live preview, conversion output validation, transfer and verified self-update.
- Signed in-place update only after separate owner-approved release verification. Do not install debug-signed builds over the published app.

A separate legacy importer is a future migration architecture, not part of this backport. No release has been authorized by this document.

# Nooir Hub — release readiness

**6 December 2026 · Documentation preparation only.** No version bump, signing run, public release or production upgrade is authorized by this page.

## Frozen acceptance inputs

- Public baseline: [v1.0.22](https://github.com/toshio2011/mihon-nooir/releases/tag/v1.0.22), 30 November 2026.
- Corrected Android source [0f19422](https://github.com/toshio2011/mihon-nooir/commit/0f19422f2f6a2f76c8e74dbccd0cfacd326b0184); signed run [47254563026](https://github.com/toshio2011/mihon-nooir/actions/runs/47254563026), artifact 15806395635.
- Windows app source [5258dc7](https://github.com/toshio2011/mihon-nooir/commit/5258dc71839e44fbe953ffce67224f1e117fef77); delivery source [b1d16e2](https://github.com/toshio2011/mihon-nooir/commit/b1d16e2cf2ab4f80ef8653d3b86250c2b261e73f), successful run [47498286535](https://github.com/toshio2011/mihon-nooir/actions/runs/47498286535), retained artifact 15924031877; evidence artifact 15923627379.
- [Testing guide](NOOIR_HUB_TESTING.md) has exact hashes and expiry dates. Preserve these artifacts; documentation changes do not change tested source identities.

## Completed for controlled testing

- [x] Corrected signed Android artifact, ABI variants and Android 16 in-place installation verification.
- [x] Native Windows isolated executable launch/close, exact managed backend setup and cancellation.
- [x] Backup transport and reading-state fixtures, legacy extension fixture and graceful managed child shutdown.
- [x] Final notice/source assembly, native member identity and retained Windows ZIP.
- [x] Both artifact links confirmed available on 6 December.
- [x] Separate public/candidate installation instructions and initial release-note draft.

## Required before public release

- [ ] Owner hands-on Android and isolated Windows tests; log actual results rather than repeating passed CI without a reason.
- [ ] Real backup round trip, representative trusted sources/extensions, reader transfer, preview and reading state. Resolve actual release-blocking defects only.
- [ ] Review branding and changed UI screens; capture actual candidate screenshots where needed. Do not relabel old images as new screenshots. [Visual coverage checklist](SCREENSHOT_COVERAGE.md) tracks embedded historical images and missing fresh captures.
- [ ] Decide desktop scope: this candidate is Windows x64 Compose, not a new Swing/macOS/Linux/ARM64 release.
- [ ] Confirm production desktop backend trust, normal data root, side-by-side upgrade and rollback. Decide final Java/backend delivery model and test the exact normal production package. Isolated QA success does not establish normal upgrade readiness.
- [ ] Select successor version, verify monotonic Android version codes, persistent package/signer, updater selection and checksum/asset compatibility from v1.0.22. Preserve original repository and download names.
- [ ] Review applicable source/notice obligations for actual final release assets. Successful isolated test packaging is not blanket legal clearance for different binaries.
- [ ] Verify guide paths, screenshots, final release notes, permanent asset URLs and checksums. Desktop contextual help uses the version tag by default; candidate builds use the exact source commit. Run `python desktop/backend-repair/verify-desktop-guides.py` on final source, verify the packaged guide ref equals the published tag, ensure every linked guide/anchor is available at that public tag, and manually click representative links. Do not delete or move published release tags. Replace draft setup text with actual supported production instructions; preserve historic release guides and links.
- [ ] Obtain owner acceptance and explicit release approval. Promote only verified final artifacts and check published assets.

[Draft release notes](NOOIR_HUB_RELEASE_DRAFT.md) — version/date/production assets intentionally unset. Do not restart evidence-only build workflows for documentation.

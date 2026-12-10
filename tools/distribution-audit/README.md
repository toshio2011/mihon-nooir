# Exact packaged distribution inventory

Run only against the actual immutable unpacked candidate, outside its directory:

`python tools/distribution-audit/inventory_package.py <package-dir> <new-evidence-dir> --application-commit <40hex> --backend-commit <40hex>`

The result records SHA-256 for every regular package file, selected native/archive/Maven/notice members, Java release metadata, deduplicated original notice bytes, and explicit unresolved nested archives or malformed members. It never copies application binaries to the evidence directory or grants redistribution clearance. Review symlinks and nested archives separately; shaded dependencies can lack metadata. Match actual final backend source, Java runtime source/build materials, Android compatibility stubs, native dependencies and notices before any distribution. This tooling is independent of the application branch to avoid superseding the active packaging acceptance run. Synthetic unit test: `python tools/distribution-audit/test_inventory_package.py`. No actual final package has been inventoried yet.

## Paired-test delivery checkpoint — 2026-12-10

The prior owner-accepted Android hotfix archive is still available at [artifact 15806395635](https://github.com/toshio2011/mihon-nooir/actions/runs/47254563026/artifacts/15806395635), ZIP SHA-256 `293509260bdc60142d023727ae290bac0179b73a784bda5ef17404c3c3199d25`; Actions retention expires 2026-12-11 03:36:07 UTC (11:36:07 MYT). Retain the original private ZIP and validate the digest; no new signing or public release authorized. Unified source `3597166d7b4f211c89d5ceb02a9240382ec96f6b` descends from accepted Android hotfix `0f19422f2f6a2f76c8e74dbccd0cfacd326b0184`. Prior full Android debug/export and panel ZIP regression [48511495261](https://github.com/toshio2011/mihon-nooir/actions/runs/48511495261) passed; it is not a signed release replacement. Current packaged Windows acceptance [48520696434](https://github.com/toshio2011/mihon-nooir/actions/runs/48520696434) remains in progress. Inventory and source-delivery review still need actual final bytes. No executable upload or promotion.

# Exact packaged distribution inventory

Run only against the actual immutable unpacked candidate, outside its directory:

`python tools/distribution-audit/inventory_package.py <package-dir> <new-evidence-dir> --application-commit <40hex> --backend-commit <40hex>`

The result records SHA-256 for every regular package file, selected native/archive/Maven/notice members, Java release metadata, deduplicated original notice bytes, and explicit unresolved nested archives or malformed members. It never copies application binaries to the evidence directory or grants redistribution clearance. Review symlinks and nested archives separately; shaded dependencies can lack metadata. Match actual final backend source, Java runtime source/build materials, Android compatibility stubs, native dependencies and notices before any distribution. This tooling is independent of the application branch to avoid superseding the active packaging acceptance run. Synthetic unit test: `python tools/distribution-audit/test_inventory_package.py`. No actual final package has been inventoried yet.
# Nooir Hub delivery checkpoint (internal QA only)

Exact rebrand/native-icon checkpoint: fbfbb2885c9a35af1298ee894642bcb0e4179856 (draft #186, based on #185). Android run 46885800816 and Windows Compose run 46885801017 passed; the native icon was extracted from the packaged executable. Stable release remains MihonNooir v1.0.22. Do not install debug APKs over a stable-signed app.

The source-generated experimental backend passed Windows x64 and Linux x64 independent rebuild and synthetic migration, bounds, rollback, backup and shutdown smoke in run 47023136109. This is not external extension compatibility, byte-identical package acceptance, or redistribution clearance. Backend investigation #180 remains separate. No production trust grant or public release.

This preflight pins the rebranded debug artifact 15606582736, verifies its outer SHA-256 and inner checksums, compares all five variants against official published v1.0.22, distinguishes the old and new display labels, and exercises the permission/variant acceptance gate without keys. The inactive signing workflow is a review-only template for the exact tested rebrand checkpoint, preserving Android package identity and signer, and requires a protected owner-approved environment and explicit dispatch. Never activate or expose credentials on an unprotected branch. The same-version emulator upgrade is diagnostic only; a subsequent release needs version increment, updater metadata and real library acceptance. No APK is signed or published by this preflight.

Remaining: review source-generated stub licenses and complete dependency/runtime distribution obligations, external extension compatibility, exact final Windows package integration, signed upgrade and physical-device acceptance.

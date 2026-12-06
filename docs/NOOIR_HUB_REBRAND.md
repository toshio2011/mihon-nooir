# Nooir Hub — rebrand implementation and release gates

> **6 December checkpoint:** both corrected signed Android and retained Windows isolated test artifacts are available. [Testing](NOOIR_HUB_TESTING.md) · [Current release readiness](NOOIR_HUB_RELEASE_READINESS.md). Original implementation checklist is retained as the compatibility contract; release/production upgrade and visual acceptance remain open.

**Read. Convert. Connect.**

Nooir Hub is the new public-facing identity planned for MihonNooir (Android and desktop). Folio Nooir remains the separate e-ink firmware project. This is an unpublished development plan, not a new release or confirmation of trademark clearance.

## Compatibility contract

- Preserve all existing Android variant application IDs (including `dev.nooir.mihontrial.foss`), signing certificates, version-code ordering, component names, provider authorities, permission identities, database/preferences and storage locations. Change labels and visual branding, not package namespaces.
- Continue to serve updates from `toshio2011/mihon-nooir` and preserve existing APK asset naming and checksum conventions. Test the current stable v1.0.22 update checker against candidate release metadata with the real architecture-specific filenames; do not publish a candidate merely to test detection. Older v1.0.17 users still require the documented manual architecture selection.
- Preserve desktop application/update identity, launcher filenames, portable archive naming, existing data directory defaults, `MIHONNOOIR_DATA_DIR` and managed backend root. Do not globally replace MihonNooir strings: historical names, identifiers, environment variables, links and release assets may be compatibility contracts.
- Keep Mihon and Suwayomi attribution, license and notice files and applicable source obligations. Replace inherited branding with independently designed Nooir Hub launcher icons, splash artwork and visible app labels. No new backend distribution approval is implied.
- Defer repository rename until existing updater, links, guides and integrations have been tested. Preserve the frozen application/QA branch and backend experiment separately.

## Approved visual direction

Raspberry pink (#E83B83), deep plum (#811344), blush (#FFF0F6), rounded NH monogram with orbit, e-reader outline, book and sparkles. The app assets are a simplified flat-vector reconstruction of the selected concept for small-size legibility, not the original raster concept. The Android launcher, monochrome icon and existing splash/header resource are replaced; Compose has a new SVG window icon. A seven-size Windows ICO (16, 24, 32, 48, 64, 128 and 256 px) is rasterized from the same NH vector geometry, with a rounded blush backdrop. The Compose jpackage configuration uses the ICO while retaining its original package/EXE name. The package QA extracts the icon from the actual EXE and checks pink/plum pixels. Full wordmark and visual verification remain pending. The legacy Swing preview executable is not rebranded by this change. The debug icon has a darker blush background to distinguish it from production.

## Implementation checklist

- [ ] Inventory build overlay scripts, resource labels and icons, splash assets, desktop Compose titles/icons/packaging and visible documentation. Classify each reference as branding, attribution, history or compatibility-critical.
- [ ] Implement independent Nooir Hub artwork (adaptive foreground/background, legacy Android and desktop icons), launcher label, splash, About screen and desktop UI; inspect light/dark rendering and small-size legibility.
- [ ] Verify every Android variant's package, signer, version code, permissions, authorities and component compatibility against v1.0.22. Run same-signature in-place update using `adb install -r`, confirm UID retained and no uninstall/data clear; verify seeded library, extensions, preferences, downloads, bookmarks, history and progress.
- [ ] Test in-app update selection against the legacy GitHub endpoint, all architectures, existing asset names/checksums and successor version semantics. Protected signing remains owner-controlled.
- [ ] Verify desktop portable updater, launcher/install identity, existing data root and synthetic library/backend migration; keep rollback possible.
- [ ] Update user guides/screenshots and publish rebrand note only once test gates and distribution review pass. Do not bump or release from this documentation-only checkpoint.

## Draft release note (publish only after verification)

### Nooir Hub — formerly MihonNooir

A new name, a new look, the same app! As our project grows beyond manga reading into conversion, libraries and e-reader transfers, it is getting an independent identity.

Existing users: update through the usual update path with the correct APK for your device. Back up important data first. The update is designed to retain your library, extensions, settings and progress. Do not uninstall or clear storage if installation fails; report any package/signature conflict. The old GitHub repository and download links will stay in place during the transition.

Nooir Hub remains an independent, unofficial project built on open-source work including Mihon and Suwayomi. Thank you to the original contributors and to everyone who has supported our journey.

**Read. Convert. Connect.**

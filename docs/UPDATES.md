# Update policy

> **Screenshot guide:** Version and update screenshots are pending; see the [illustrated Android guide](ANDROID_VISUAL_GUIDE.md) for release-source screen captures.

## Keeping the app up to date

[Official Android v1.0.22 and desktop previews](https://github.com/toshio2011/mihon-nooir/releases/tag/v1.0.22) share the same product version. Android's official signing identity and v1.0.21 in-place upgrade were verified; Windows remains an unsigned preview. See the [release notes](releases/v1.0.22.md).

[Official Android v1.0.20](https://github.com/toshio2011/mihon-nooir/releases/tag/v1.0.20) was published 24 November 2026. It retains package `dev.nooir.mihontrial.foss` and the official v1.0.19 signing certificate. All five APKs passed checks; Android 16 emulator upgrade retained the package UID. [Publication](https://github.com/toshio2011/mihon-nooir/actions/runs/45402302298) promoted exact signed artifact 14905454241 after byte-for-byte verification. Not every device or library migration has been tested.

**Upgrading from official v1.0.19 or v1.0.18:** back up first; use the architecture-aware in-app updater or manually install the matching APK over the existing app.

**Upgrading from official v1.0.17:** back up library and important downloads, then download the correct APK manually. The previous updater could choose the wrong CPU architecture. Most modern phones use [ARM64](https://github.com/toshio2011/mihon-nooir/releases/download/v1.0.22/app-arm64-v8a-foss.apk); use the [universal APK](https://github.com/toshio2011/mihon-nooir/releases/download/v1.0.22/app-universal-foss.apk) if uncertain. Verify against the release checksums. Install over the existing app; never uninstall/clear data to resolve an unexpected signature conflict. Older test-signed APKs (including v1.0.12) may use a different key.

Since v1.0.18, the app directs the in-app update checker to this repository, selects an architecture-compatible official FOSS APK, and opens the official download in a browser with Android's normal installation approval. Do not install CI/debug or separate QA artifacts over the official app.

See [installation](GETTING_STARTED.md) and [v1.0.20 release verification](releases/v1.0.20.md).

### In-app updates since v1.0.21

The Android self-updater restores in-app download and user-confirmed Android installation with checks for official release URL, ABI, SHA-256, exact package, newer version and existing signing identity. Only the normal install-source permission is restored in the verified v1.0.21 build; privileged or silent installation remains disabled. The separate Windows Compose updater accepts only newer stable combined tags containing the dedicated Compose portable ZIP and checksum. It prepares a new app folder without overwriting the running version; users close the old app and launch the new version themselves.

See [Android update instructions](GETTING_STARTED.md#updating-mihonnooir) and [Windows update instructions](WINDOWS_COMPOSE_PREVIEW_GUIDE.md#update-mihonnooir). Public release-to-release updater behavior and physical user-library preservation have not been demonstrated. Windows packages are unsigned.

### Upcoming Mihon backport migration policy (unreleased)

The isolated candidate keeps Mihon v0.21.3 pinned and preserves upstream migration numbering: 20 adds a nullable extension-store icon column; 21 normalizes missing/blank scanlators. Maintain legacy `.tachibk` import and extension-library 1.4/1.6 compatibility. A successful build does not establish an in-place migration guarantee. Before publication, verify a same-signature upgrade on a disposable seeded profile, old and current backup restoration, existing downloads and conversions, extension compatibility and Android–Windows backup interchange. Retain independent backups; APK downgrade is not a database recovery plan. Windows uses its own backend/database and is not migrated by these Android SQL changes. No version or publication change is implied.

### Nooir Hub development candidate (not an official update)

The same-version signed test candidate at application commit `ca23f00aeb6323f2837660fd7635f24ec4aaba4d` passed all five variant identity, certificate and permission checks and an Android 16 in-place upgrade retaining the existing UID. [Verification run](https://github.com/toshio2011/mihon-nooir/actions/runs/47977174330). The owner has started physical testing; full migration and restore acceptance remain open. Public v1.0.22 remains the recommended download for ordinary users. The next public release must have a newer version/versionCode and retain the existing signing key and updater contract.

### Contributor policy

Follow the [release playbook](RELEASE_PLAYBOOK.md) and reuse the proven signing workflow and required reviewer approval. Keep the independent numeric version in `config/version.txt`. Publish official Android `vX.Y.Z` release tags with the five FOSS APKs and SHA-256 checksums, using the established persistent key. Repository secrets `ANDROID_KEYSTORE_B64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD` must never be committed. Verify signing and in-place upgrade before owner-approved publication. For v1.0.20, [signed verification](https://github.com/toshio2011/mihon-nooir/actions/runs/45363123609) and [artifact promotion](https://github.com/toshio2011/mihon-nooir/actions/runs/45402302298) are separate; publish only the verified artifact and check all uploaded assets before making the release public. Never automatically publish just because upstream Mihon changes. Combined tags include unsigned Windows x64 Compose and alternative native previews; preserve the platform-specific checksum manifest and asset name.

## Keeping up with upstream Mihon

`.github/workflows/watch-mihon.yml` runs daily (and manually) to check Mihon's default branch against the pinned commit in `config/mihon-upstream.sha`. It opens or updates one issue when commits differ.

Integration upgrades: compare commits → patch code on a branch → run tests/build → verify conversion and transfer → update SHA in reviewed PR → release stable-signed APK under new fork version. This prevents fast Mihon upstream changes from breaking Nooir-specific code.

## Formats and metadata

- XTC/XTCH: portable native title/author, chapters and image pages. Normal exports omit the private JSON trailer by default; the optional extended-metadata setting can add it for compatible experimental workflows. Folio Nooir does not consume a standard in-file XTC/XTCH synopsis; a future optional sidecar would need reader support.
- EPUB 2 Classic: OPF 2.0, NCX chapters and traditional `meta name=cover` pointing to a real image.
- EPUB 3 Modern: preserved OPF 3.0 / nav XHTML exporter with book metadata.
- CBZ: ComicInfo.xml fields and chapter bookmarks.
- Download originals intact so the user can later change export format without downloading again.

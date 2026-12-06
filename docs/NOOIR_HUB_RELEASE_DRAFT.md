# Nooir Hub — draft release notes (unpublished)

**Read. Convert. Connect.**

> Version, date and production desktop delivery model remain unset until owner testing and release acceptance. This is not a release announcement.

## A new name, the same project

MihonNooir is becoming Nooir Hub as the project grows beyond manga reading into conversion, libraries and e-reader transfers. The pink/plum NH identity is implemented in Android and Windows Compose test candidates. The existing repository, Android package identity and compatibility-critical filenames remain unchanged. Folio Nooir is a separate e-reader firmware project.

## Candidate highlights since v1.0.22

- Android: fullscreen Original/Converted preview, source-page and converted-screen navigation, cancellation and bitmap lifetime correction for the reported Android 16 preview crash.
- Windows Compose: live conversion preview, library search/sort/filter improvements, reader controls and layout/fullscreen options where available. Distinguish new changes from features already shipped in v1.0.22.
- Windows backend: repaired isolated Suwayomi path, legacy fixture compatibility, reading-state persistence and normal owned-server shutdown; source and notice materials included with the retained test package.
- Existing export formats, firmware-aware presets, local/web/PDF conversion and transfer remain within documented platform and firmware limits.

## Updating

Back up the library and important downloads. Corrected signed Android CI upgrade retained the package UID. Successor-version updater and physical library acceptance remain open. Do not uninstall or clear data on an unexpected conflict.

The Windows test package uses external Java 21, PowerShell 7 and isolated data. It is not a normal production upgrade. Earlier native Swing previews are separate and are not newly rebranded by this candidate.

Nooir Hub is independent and unofficial, based on open-source work including [Mihon](https://github.com/mihonapp/mihon) and [Suwayomi](https://github.com/Suwayomi/Suwayomi-Server). Preserve their attribution and applicable licenses/source access. No books or manga sources bundled.

[Testing](NOOIR_HUB_TESTING.md) · [Release readiness](NOOIR_HUB_RELEASE_READINESS.md) · [User guides](README.md)
